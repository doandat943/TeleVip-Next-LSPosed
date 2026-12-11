package com.magiii.televipnext.features.ui;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageSnapshotExtractor;
import com.magiii.televipnext.features.stories.DisableStories;
import com.magiii.televipnext.features.ui.PeerBadgeKind.Glyph;
import com.magiii.televipnext.features.ui.PeerBadgeResolver.AvatarContext;
import com.magiii.televipnext.features.ui.PeerBadgeResolver.PeerSnapshot;
import com.magiii.televipnext.features.ui.PeerBadgeResolver.ResolvedBadge;
import com.magiii.televipnext.features.ui.PeerBadgesConfig.Config;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.ArgsResolver;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.SimpleTextView;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders configurable 3-layer Peer Badges (Relationship, Intrinsic, and Supplemental) across
 * Telegram Users, Bots, Groups, Forums, Channels, and TeleVip local/context states via three
 * root-level hooks covering the entire app:
 * <ol>
 *   <li>Story-ring avatars ({@code StoriesUtilities.drawAvatarWithStory}) — draws single highest-priority
 *       circular badge above story rings and skips the top Story bar</li>
 *   <li>All other avatars ({@code ImageReceiver#setForUserOrChat} / {@code setImage} / {@code draw}) —
 *       universally covers Contacts, Channel Subscribers, Admins, Banned lists, Chat Header,
 *       Share/Forward sheet, Join Requests, Reactions, Search, and Voice Chats</li>
 *   <li>User, Bot &amp; Group/Channel Profiles ({@code ProfileActivity}) — dedicated centered multi-pill
 *       strip directly below the Name &amp; Status block</li>
 * </ol>
 */
public final class PeerBadges {

    private static final int RING_LIGHT = 0xFFFFFFFF;
    private static final int RING_DARK = 0xFF1D2733;
    private static final int PILL_BORDER_COLOR = 0x44FFFFFF;

    private static final float PROFILE_STRIP_PILL_HEIGHT_DP = 20f;
    private static final float PROFILE_STRIP_ROW_GAP_DP = 5f;
    private static final float PROFILE_STRIP_VERT_PAD_DP = 2f;
    private static final float PROFILE_STRIP_TOP_GAP_DP = 5f;
    private static final float PROFILE_STRIP_SIDE_INSET_DP = 16f;
    private static final float PROFILE_STRIP_PILL_GAP_DP = 6f;
    private static final float PROFILE_STRIP_PAD_LEFT_DP = 7f;
    private static final float PROFILE_STRIP_PAD_RIGHT_DP = 8f;
    private static final float PROFILE_STRIP_ICON_DP = 10.5f;
    private static final float PROFILE_STRIP_ICON_GAP_DP = 4f;
    private static final float PROFILE_STRIP_TEXT_DP = 11.5f;
    private static final float PROFILE_STRIP_COLLAPSE_END_DP = 48f;
    private static final float PROFILE_STRIP_COLLAPSE_SPAN_DP = 36f;
    private static final float PROFILE_STRIP_EXPAND_START_DP = 180f;
    private static final float PROFILE_STRIP_EXPAND_SPAN_DP = 45f;

    private static final float AVATAR_MIN_DP = 34f;
    private static final float AVATAR_MAX_DP = 72f;
    private static final float AVATAR_MAX_ASPECT_DIFF_DP = 4f;
    private static final float BADGE_DIAMETER_DP = 16.5f;
    private static final float BADGE_COMPACT_DIAMETER_DP = 15f;
    private static final float BADGE_COMPACT_THRESHOLD_DP = 44f;
    private static final float BADGE_RING_STROKE_DP = 1.5f;
    private static final float MIN_VISIBLE_ALPHA = 0.02f;
    private static final long THEME_CACHE_TTL_MS = 250L;
    private static final String EXTRA_ORIG_DIALOG_ID = "televipnext_peerbadge_orig_dialog_id";

    private static volatile boolean initialized = false;
    private static final ThreadLocal<Integer> STORY_DRAW_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Integer> SET_USER_OR_CHAT_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_PROFILE_APPLY = new ThreadLocal<>();

    /** Maps bound ImageReceiver instances to their signed Telegram dialogId (+userId / -chatId). */
    private static final Map<Object, Long> IMAGE_RECEIVER_PEER_ID =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Weakly tracks recently badged avatar views for instant invalidation on Settings toggles. */
    private static final Map<View, Boolean> LIVE_AVATAR_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, ProfileStripHost> LIVE_PROFILES =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Tracks ProfileActivity header root containers so R8-flattened header avatars are excluded cleanly. */
    private static final Map<ViewGroup, Boolean> PROFILE_HEADER_CONTAINERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    // Entity field caches
    private static final ConcurrentHashMap<Class<?>, UserFieldSet> USER_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ChatFieldSet> CHAT_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, UserFullFieldSet> USER_FULL_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> ADMIN_RIGHTS_FLAGS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> TL_CONTACT_MUTUAL_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> CHAT_CHANNEL_PARTICIPANT_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Field> RV_CHAT_ACTIVITY_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Boolean> STORY_BAR_CLASS_CACHE = new ConcurrentHashMap<>();
    private static final Field NO_FIELD_SENTINEL = resolveNoFieldSentinel();
    private static final Class<?> CLASS_NOT_FOUND = void.class;

    private static volatile boolean contactsControllerScanned = false;
    private static volatile Method contactsGetInstanceMethod;
    private static volatile Field contactsDictField;

    private static volatile boolean groupAdminReflectionScanned = false;
    private static volatile Class<?> cachedChatActivityClass;
    private static volatile Field chatActivityCurrentChatField;
    private static volatile Field mcChannelAdminsField;
    private static volatile Method lsaGetMethod;
    private static volatile Class<?> cachedChCreatorClass;
    private static volatile Class<?> cachedChAdminClass;
    private static volatile Class<?> cachedChPartBaseClass;
    private static volatile Class<?> cachedGrCreatorClass;
    private static volatile Class<?> cachedGrAdminClass;
    private static volatile Field chatFullParticipantsField;
    private static volatile Field chatParticipantsListField;
    private static volatile Field chatParticipantUserIdField;

    // ImageReceiver & AvatarStoryParams reflection caches
    private static volatile boolean imageReceiverScanned = false;
    private static volatile Field imgXField;
    private static volatile Field imgYField;
    private static volatile Field imgWField;
    private static volatile Field imgHField;
    private static volatile Field imgParentViewField;
    private static volatile Field imgVisibleField;
    private static volatile Field imgAlphaField;
    private static volatile Method imgGetXMethod;
    private static volatile Method imgGetYMethod;
    private static volatile Method imgGetWMethod;
    private static volatile Method imgGetHMethod;
    private static volatile Method imgGetParentViewMethod;
    private static volatile Method imgGetVisibleMethod;
    private static volatile Method imgGetAlphaMethod;

    private static volatile boolean paramsReflectionScanned = false;
    private static volatile Field paramsOrigRectField;
    private static volatile Field paramsAlphaField;

    private static volatile Class<?> cachedUserClass;
    private static volatile Class<?> cachedChatClass;
    private static volatile Class<?> cachedChatMessageCellClass;
    private static volatile Class<?> cachedRecyclerViewClass;
    private static volatile Class<?> cachedProfileActivityClass;
    private static volatile Class<?> cachedDialogStoriesCellClass;
    private static volatile Class<?> cachedProfileStoriesViewClass;
    private static volatile Class<?> cachedAvatarDrawableClass;

    private static volatile long lastThemeCheckMs = 0L;
    private static volatile boolean cachedIsLightTheme = true;

    private static final class UiMain {
        static final Handler HANDLER = new Handler(Looper.getMainLooper());
    }

    private static final class BadgePaints {
        static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint RING = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint ICON_STROKE = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint ICON_FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Paint PILL_MEASURE = new Paint(Paint.ANTI_ALIAS_FLAG);
        static final Path PATH = new Path();
        static final RectF TMP_RECT = new RectF();

        static {
            FILL.setStyle(Paint.Style.FILL);
            RING.setStyle(Paint.Style.STROKE);
            ICON_STROKE.setStyle(Paint.Style.STROKE);
            ICON_STROKE.setStrokeCap(Paint.Cap.ROUND);
            ICON_STROKE.setStrokeJoin(Paint.Join.ROUND);
            ICON_FILL.setStyle(Paint.Style.FILL);
            PILL_MEASURE.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }
    }

    private static final class UserFieldSet {
        final Field id;
        final Field mutualContact;
        final Field closeFriend;
        final Field bot;
        final Field botChatHistory;
        final Field botCanEdit;
        final Field botNoChats;
        final Field botBusiness;
        final Field botInlineGeo;
        final Field botInlinePlaceholder;
        final Field botForumView;
        final Field deleted;
        final Field support;
        final Field contactRequirePremium;
        final Field restricted;
        final Field paidStars;

        UserFieldSet(Class<?> cls) {
            id = findTypedField(cls, "TLRPC$User", "id", long.class);
            mutualContact = findTypedField(cls, "TLRPC$User", "mutual_contact", boolean.class);
            closeFriend = findTypedField(cls, "TLRPC$User", "close_friend", boolean.class);
            bot = findTypedField(cls, "TLRPC$User", "bot", boolean.class);
            botChatHistory = findTypedField(cls, "TLRPC$User", "bot_chat_history", boolean.class);
            botCanEdit = findTypedField(cls, "TLRPC$User", "bot_can_edit", boolean.class);
            botNoChats = findTypedField(cls, "TLRPC$User", "bot_nochats", boolean.class);
            botBusiness = findTypedField(cls, "TLRPC$User", "bot_business", boolean.class);
            botInlineGeo = findTypedField(cls, "TLRPC$User", "bot_inline_geo", boolean.class);
            botInlinePlaceholder = findTypedField(cls, "TLRPC$User", "bot_inline_placeholder", String.class);
            botForumView = findTypedField(cls, "TLRPC$User", "bot_forum_view", boolean.class);
            deleted = findTypedField(cls, "TLRPC$User", "deleted", boolean.class);
            support = findTypedField(cls, "TLRPC$User", "support", boolean.class);
            contactRequirePremium = findTypedField(cls, "TLRPC$User", "contact_require_premium", boolean.class);
            restricted = findTypedField(cls, "TLRPC$User", "restricted", boolean.class);
            paidStars = findTypedField(cls, "TLRPC$User", "send_paid_messages_stars", long.class);
        }
    }

    private static final class ChatFieldSet {
        final Field id;
        final Field creator;
        final Field adminRights;
        final Field moderator;
        final Field broadcast;
        final Field megagroup;
        final Field forum;
        final Field gigagroup;
        final Field monoforum;
        final Field noForwards;
        final Field slowmodeEnabled;
        final Field restricted;
        final Field joinToSend;
        final Field joinRequest;
        final Field paidStars;

        ChatFieldSet(Class<?> cls) {
            id = findTypedField(cls, "TLRPC$Chat", "id", long.class);
            creator = findTypedField(cls, "TLRPC$Chat", "creator", boolean.class);
            adminRights = findAnyField(cls, "TLRPC$Chat", "admin_rights");
            moderator = findTypedField(cls, "TLRPC$Chat", "moderator", boolean.class);
            broadcast = findTypedField(cls, "TLRPC$Chat", "broadcast", boolean.class);
            megagroup = findTypedField(cls, "TLRPC$Chat", "megagroup", boolean.class);
            forum = findTypedField(cls, "TLRPC$Chat", "forum", boolean.class);
            gigagroup = findTypedField(cls, "TLRPC$Chat", "gigagroup", boolean.class);
            monoforum = findTypedField(cls, "TLRPC$Chat", "monoforum", boolean.class);
            noForwards = findTypedField(cls, "TLRPC$Chat", "noforwards", boolean.class);
            slowmodeEnabled = findTypedField(cls, "TLRPC$Chat", "slowmode_enabled", boolean.class);
            restricted = findTypedField(cls, "TLRPC$Chat", "restricted", boolean.class);
            joinToSend = findTypedField(cls, "TLRPC$Chat", "join_to_send", boolean.class);
            joinRequest = findTypedField(cls, "TLRPC$Chat", "join_request", boolean.class);
            paidStars = findTypedField(cls, "TLRPC$Chat", "send_paid_messages_stars", long.class);
        }
    }

    private static final class UserFullFieldSet {
        final Field blocked;
        final Field contactRequirePremium;
        final Field noForwardsPeer;
        final Field voiceForbidden;
        final Field readDatesPrivate;

        UserFullFieldSet(Class<?> cls) {
            blocked = findTypedField(cls, "TLRPC$UserFull", "blocked", boolean.class);
            contactRequirePremium = findTypedField(cls, "TLRPC$UserFull", "contact_require_premium", boolean.class);
            noForwardsPeer = findTypedField(cls, "TLRPC$UserFull", "noforwards_peer_enabled", boolean.class);
            voiceForbidden = findTypedField(cls, "TLRPC$UserFull", "voice_messages_forbidden", boolean.class);
            readDatesPrivate = findTypedField(cls, "TLRPC$UserFull", "read_dates_private", boolean.class);
        }
    }

    private PeerBadges() {}

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        try {
            PeerBadgesConfig.addListener(PeerBadges::refreshLiveViews);
            MessageFilterConfig.addListener(PeerBadges::refreshLiveViews);
            hookAvatarStoryDraw();
            hookImageReceiverAvatars();
            hookProfileActivity();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void refreshLiveViews() {
        try {
            UiMain.HANDLER.post(() -> {
                List<Object> profiles;
                synchronized (LIVE_PROFILES) {
                    profiles = new ArrayList<>(LIVE_PROFILES.keySet());
                }
                for (Object profile : profiles) {
                    if (profile != null) {
                        applyToProfile(profile);
                    }
                }
                List<View> avatarViews;
                synchronized (LIVE_AVATAR_VIEWS) {
                    avatarViews = new ArrayList<>(LIVE_AVATAR_VIEWS.keySet());
                }
                for (View v : avatarViews) {
                    if (v != null && v.isAttachedToWindow()) {
                        v.invalidate();
                    }
                }
            });
        } catch (Throwable ignored) {}
    }

    // -------------------------------------------------------------------------
    // 1. Story-Ring Avatars (StoriesUtilities.drawAvatarWithStory)
    // -------------------------------------------------------------------------

    private static void hookAvatarStoryDraw() {
        Class<?> suClass = ClassLoad.getClass(ClassNames.STORIES_UTILITIES, Utils.classLoader, false);
        Class<?> paramsClass = ClassLoad.getClass(ClassNames.AVATAR_STORY_PARAMS, Utils.classLoader, false);
        if (suClass == null) return;

        if (paramsClass != null) {
            ensureParamsReflection(paramsClass);
        }

        final String isDscField = Obfuscate.getFieldName("AvatarStoryParams", "isDialogStoriesCell");
        final boolean hasIsDsc = paramsClass != null
                && ReflectHelper.findFieldIfExists(paramsClass, isDscField) != null;

        String drawMethod = Obfuscate.getMethodName("StoriesUtilities", "drawAvatarWithStory");
        for (Method m : suClass.getDeclaredMethods()) {
            if (!m.getName().equals(drawMethod) || !Modifier.isStatic(m.getModifiers())
                    || m.getReturnType() != void.class || m.getParameterCount() < 5) {
                continue;
            }
            Class<?>[] p = m.getParameterTypes();
            if (p[0] == long.class && p[1] == Canvas.class && !p[2].isPrimitive()
                    && p[3] == boolean.class && (paramsClass == null ? !p[4].isPrimitive() : p[4] == paramsClass)) {
                HMethod.hookMethod(m, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        Integer prev = STORY_DRAW_DEPTH.get();
                        STORY_DRAW_DEPTH.set((prev != null ? prev : 0) + 1);
                        Config cfg = PeerBadgesConfig.getCached();
                        if (!cfg.hasAnyActiveWork() || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR)) return;
                        if (param.args == null || param.args.length < 5) return;
                        long argId = param.args[0] instanceof Long ? (Long) param.args[0] : 0L;
                        long origId = resolveOriginalDialogId(argId, null, DisableStories.ORIGINAL_AVATAR_DIALOG_ID.get());
                        if (origId != 0L) {
                            param.setObjectExtra(EXTRA_ORIG_DIALOG_ID, origId);
                        }
                    }

                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        Integer cur = STORY_DRAW_DEPTH.get();
                        int nextDepth = cur != null ? cur - 1 : 0;
                        if (nextDepth <= 0) {
                            STORY_DRAW_DEPTH.remove();
                        } else {
                            STORY_DRAW_DEPTH.set(nextDepth);
                            return;
                        }
                        if (param.hasThrowable()) return;
                        Config cfg = PeerBadgesConfig.getCached();
                        if (!cfg.hasAnyActiveWork() || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR)) return;
                        if (param.args == null || param.args.length < 5) return;
                        Object paramsObj = param.args[4];

                        long argId = param.args[0] instanceof Long ? (Long) param.args[0] : 0L;
                        Object extra = param.getObjectExtra(EXTRA_ORIG_DIALOG_ID);
                        Long extraId = extra instanceof Long ? (Long) extra : null;
                        long dialogId = resolveOriginalDialogId(
                                argId, extraId, DisableStories.ORIGINAL_AVATAR_DIALOG_ID.get());
                        if (dialogId == 0L) return;

                        Canvas canvas = param.args[1] instanceof Canvas ? (Canvas) param.args[1] : null;
                        Object imageReceiver = param.args[2];
                        if (canvas == null || imageReceiver == null) return;

                        ensureImageReceiverReflection(imageReceiver);
                        View parentView = readImageReceiverParentView(imageReceiver);
                        // Telegram passes AvatarStoryParams(true) (isStoryCell=true) for BOTH the top
                        // Story bar (DialogStoriesCell$StoryCell) AND ChatAvatarContainer (Chat Header).
                        // Story bar hosts are excluded via isDrawableAvatarHost -> isStoryBarHost;
                        // only fall back to the params flag when parentView cannot be resolved.
                        if (parentView == null && isDialogStoriesCell(paramsObj, hasIsDsc, isDscField)) {
                            return;
                        }
                        if (!isDrawableAvatarHost(parentView, imageReceiver)) return;

                        if (paramsObj != null) {
                            ensureParamsReflection(paramsObj.getClass());
                        }
                        float alpha = combineAlpha(readParamsAlpha(paramsObj), readImageReceiverAlpha(imageReceiver));
                        if (!isAlphaVisible(alpha)) return;

                        RectF origRect = readParamsOriginalRect(paramsObj);
                        float x, y, w, h;
                        if (origRect != null && origRect.width() > 0f && origRect.height() > 0f) {
                            x = origRect.left;
                            y = origRect.top;
                            w = origRect.width();
                            h = origRect.height();
                        } else {
                            x = readFloat(imageReceiver, imgXField, imgGetXMethod);
                            y = readFloat(imageReceiver, imgYField, imgGetYMethod);
                            w = readFloat(imageReceiver, imgWField, imgGetWMethod);
                            h = readFloat(imageReceiver, imgHField, imgGetHMethod);
                        }

                        float density = resolveDensity(parentView);
                        if (!isEligibleAvatarSize(w, h, density)) return;

                        ResolvedBadge badge = resolveAvatarBadgeForHost(dialogId, parentView, cfg);
                        if (badge == null) return;

                        drawAvatarCornerBadge(canvas, parentView, badge, x, y, w, h, density, alpha);
                    }
                });
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. Universal Non-Story Avatars (ImageReceiver#setForUserOrChat / setImage / draw)
    // -------------------------------------------------------------------------

    private static void hookImageReceiverAvatars() {
        Class<?> irCls = ClassLoad.getClass(ClassNames.IMAGE_RECEIVER, Utils.classLoader, false);
        if (irCls == null) return;

        Class<?> userCls = getUserClass();
        Class<?> tlObjCls = userCls != null ? userCls.getSuperclass() : null;
        if (tlObjCls == Object.class) tlObjCls = null;

        Method setForUserOrChat = findSetForUserOrChatMethod(irCls, tlObjCls);
        Method masterSetImage = findMasterSetImageMethod(irCls);
        Method drawCanvas = findDrawCanvasMethod(irCls);
        if (setForUserOrChat == null || drawCanvas == null) return;

        HMethod.hookMethod(setForUserOrChat, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Integer prev = SET_USER_OR_CHAT_DEPTH.get();
                SET_USER_OR_CHAT_DEPTH.set((prev != null ? prev : 0) + 1);
                if (param.thisObject == null || param.args == null || param.args.length < 2) return;
                if (param.args[1] instanceof Drawable && cachedAvatarDrawableClass == null) {
                    cachedAvatarDrawableClass = param.args[1].getClass();
                }
                long dialogId = extractDialogIdFromEntity(param.args[0]);
                if (dialogId != 0L) {
                    IMAGE_RECEIVER_PEER_ID.put(param.thisObject, dialogId);
                } else {
                    IMAGE_RECEIVER_PEER_ID.remove(param.thisObject);
                }
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Integer cur = SET_USER_OR_CHAT_DEPTH.get();
                int next = cur != null ? cur - 1 : 0;
                if (next <= 0) {
                    SET_USER_OR_CHAT_DEPTH.remove();
                } else {
                    SET_USER_OR_CHAT_DEPTH.set(next);
                }
            }
        });

        if (masterSetImage != null) {
            HMethod.hookMethod(masterSetImage, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    Integer depth = SET_USER_OR_CHAT_DEPTH.get();
                    if (depth != null && depth > 0) return;

                    Object imgLoc = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                    Object thumbLoc = (param.args != null && param.args.length > 2) ? param.args[2] : null;
                    Object mediaLoc = (param.args != null && param.args.length > 4) ? param.args[4] : null;
                    Object thumb = (param.args != null && param.args.length > 6) ? param.args[6] : null;
                    Object parentObj = (param.args != null && param.args.length > 9) ? param.args[9] : null;

                    long parentDialogId = extractDialogIdFromEntity(parentObj);
                    int action = decideMasterSetImageBinding(
                            imgLoc != null || thumbLoc != null || mediaLoc != null,
                            thumb != null,
                            isAvatarDrawable(thumb),
                            parentObj != null,
                            parentDialogId);
                    if (action == BIND_UPDATE) {
                        // Covers direct avatar loads (setImage(..., thumb, userOrChat)) and
                        // ImageReceiver#setBackupImage() attach reloads where thumb is strippedBitmap
                        // (BitmapDrawable) rather than AvatarDrawable.
                        IMAGE_RECEIVER_PEER_ID.put(param.thisObject, parentDialogId);
                    } else if (action == BIND_REMOVE) {
                        IMAGE_RECEIVER_PEER_ID.remove(param.thisObject);
                    }
                }
            });
        }

        HMethod.hookMethod(drawCanvas, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (param.hasThrowable() || Boolean.FALSE.equals(param.getResult())) return;
                // Skip off-UI-thread draws (BackgroundThreadDrawHolder != null)
                if (param.args != null && param.args.length >= 2 && param.args[1] != null) return;
                Integer storyDepth = STORY_DRAW_DEPTH.get();
                if (storyDepth != null && storyDepth > 0) return;

                Object ir = param.thisObject;
                if (ir == null) return;
                Long dialogIdObj = IMAGE_RECEIVER_PEER_ID.get(ir);
                if (dialogIdObj == null) return;
                long dialogId = dialogIdObj;
                if (dialogId == 0L) return;

                Config cfg = PeerBadgesConfig.getCached();
                if (!cfg.hasAnyActiveWork() || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR)) return;

                Canvas canvas = (param.args != null && param.args.length >= 1 && param.args[0] instanceof Canvas)
                        ? (Canvas) param.args[0] : null;
                if (canvas == null) return;

                ensureImageReceiverReflection(ir);
                View parentView = readImageReceiverParentView(ir);
                if (!isDrawableAvatarHost(parentView, ir)) return;

                float alpha = readImageReceiverAlpha(ir);
                if (!isAlphaVisible(alpha)) return;

                float x = readFloat(ir, imgXField, imgGetXMethod);
                float y = readFloat(ir, imgYField, imgGetYMethod);
                float w = readFloat(ir, imgWField, imgGetWMethod);
                float h = readFloat(ir, imgHField, imgGetHMethod);

                float density = resolveDensity(parentView);
                if (!isEligibleAvatarSize(w, h, density)) return;

                ResolvedBadge badge = resolveAvatarBadgeForHost(dialogId, parentView, cfg);
                if (badge == null) return;

                drawAvatarCornerBadge(canvas, parentView, badge, x, y, w, h, density, alpha);
            }
        });
    }

    private static boolean isDrawableAvatarHost(View parentView, Object imageReceiver) {
        if (isExcludedAvatarHost(parentView)) return false;
        if (parentView != null && (parentView.getVisibility() != View.VISIBLE
                || !isAlphaVisible(parentView.getAlpha()))) {
            return false;
        }
        return isImageReceiverVisible(imageReceiver);
    }

    private static ResolvedBadge resolveAvatarBadgeForHost(long dialogId, View parentView, Config cfg) {
        MessagesController mc = MessagesController.getMessagesController();
        if (mc == null) return null;
        long groupChatId = resolveActiveGroupChatId(parentView);
        if (groupChatId > 0L) {
            // In group chat history, render strictly the sender's role inside this group.
            if (dialogId <= 0L || !cfg.isBadgeEnabled(PeerBadgeKind.GROUP_MEMBER_ROLE)) {
                return null;
            }
            int role = lookupGroupMemberRole(mc, groupChatId, dialogId);
            return PeerBadgeResolver.resolveGroupMemberRoleBadge(cfg, role);
        }
        PeerSnapshot snap = extractSnapshotByDialogId(mc, dialogId, cfg, false);
        return PeerBadgeResolver.resolveAvatarBadge(cfg, snap, AvatarContext.STANDARD);
    }

    private static void drawAvatarCornerBadge(
            Canvas canvas, View parentView, ResolvedBadge badge,
            float x, float y, float w, float h, float density, float alpha) {
        if (parentView != null) {
            LIVE_AVATAR_VIEWS.put(parentView, Boolean.TRUE);
        }
        float boundsW = (parentView != null && parentView.getWidth() > 0)
                ? parentView.getWidth() : canvas.getWidth();
        float boundsH = (parentView != null && parentView.getHeight() > 0)
                ? parentView.getHeight() : canvas.getHeight();
        boolean isParentRtl = parentView != null
                && parentView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        boolean avatarOnRight = resolveAvatarOnRight(x, w, boundsW, isParentRtl);
        drawCornerBadge(canvas, badge, x, y, w, boundsW, boundsH, density, avatarOnRight, alpha);
    }

    private static boolean isExcludedAvatarHost(View parentView) {
        if (parentView == null) return false;
        Class<?> cls = parentView.getClass();

        // Exclude inline message/media/quote/forwarded ImageReceivers hosted by ChatMessageCell;
        // incoming group sender avatars attach to ChatActivity's RecyclerView (chatListView).
        Class<?> msgCellCls = getChatMessageCellClass();
        if (msgCellCls != null && msgCellCls.isInstance(parentView)) {
            return true;
        }

        // Exclude ProfileActivity's header avatar (shrinks through 72..34dp during scroll;
        // ProfileActivity already renders the dedicated PeerBadgeStripView below Name/Status).
        // Group member UserCells inside ProfileActivity's list sit inside RecyclerListView, not
        // directly inside ProfileActivity's header container (2+ extra hops away).
        Class<?> profileCls = getProfileActivityClass();
        if (profileCls != null && cls.getEnclosingClass() == profileCls) {
            return true;
        }
        ViewParent vp = parentView.getParent();
        if (vp instanceof ViewGroup && PROFILE_HEADER_CONTAINERS.containsKey(vp)) {
            return true;
        }
        ViewParent vpp = vp != null ? vp.getParent() : null;
        if (vpp instanceof ViewGroup && PROFILE_HEADER_CONTAINERS.containsKey(vpp)) {
            return true;
        }

        // Exclude top Story bar (DialogStoriesCell$StoryCell) and ProfileStoriesView on both
        // unobfuscated and R8-flattened clients.
        if (isStoryBarHost(parentView)) return true;
        return false;
    }

    private static boolean isStoryBarHost(View view) {
        if (view == null) return false;
        Class<?> dscCls = getDialogStoriesCellClass();
        Class<?> psvCls = getProfileStoriesViewClass();
        Class<?> cls = view.getClass();
        Boolean cached = STORY_BAR_CLASS_CACHE.get(cls);
        if (cached == null) {
            boolean match = isStoryBarViewClass(cls, dscCls, psvCls);
            STORY_BAR_CLASS_CACHE.putIfAbsent(cls, match);
            cached = match;
        }
        if (cached) return true;
        ViewParent p = view.getParent();
        for (int hops = 0; p != null && hops < 4; hops++, p = p.getParent()) {
            if ((dscCls != null && dscCls.isInstance(p))
                    || (psvCls != null && psvCls.isInstance(p))
                    || isStoryBarClassName(p.getClass().getName())) {
                return true;
            }
        }
        return false;
    }

    static boolean isStoryBarViewClass(Class<?> cls, Class<?> dialogStoriesCellCls, Class<?> profileStoriesViewCls) {
        if (cls == null) return false;
        if (isStoryBarClassName(cls.getName())) return true;
        if (dialogStoriesCellCls != null) {
            if (dialogStoriesCellCls.isAssignableFrom(cls)
                    || cls.getEnclosingClass() == dialogStoriesCellCls
                    || findFirstFieldOfType(cls, dialogStoriesCellCls) != null) {
                return true;
            }
        }
        if (profileStoriesViewCls != null) {
            if (profileStoriesViewCls.isAssignableFrom(cls)
                    || cls.getEnclosingClass() == profileStoriesViewCls
                    || findFirstFieldOfType(cls, profileStoriesViewCls) != null) {
                return true;
            }
        }
        return false;
    }

    static boolean isStoryBarClassName(String className) {
        return className != null
                && (className.contains("DialogStoriesCell") || className.contains("ProfileStoriesView"));
    }

    static Method findSetForUserOrChatMethod(Class<?> irCls, Class<?> tlObjCls) {
        if (irCls == null) return null;
        Method match = null;
        int count = 0;
        for (Method m : irCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 6) continue;
            boolean p0Ok = tlObjCls != null
                    ? p[0] == tlObjCls
                    : (!p[0].isPrimitive() && p[0] != Object.class && p[0] != String.class);
            if (p0Ok && p[1] == Drawable.class && p[2] == Object.class
                    && p[3] == boolean.class && p[4] == int.class && p[5] == boolean.class) {
                match = m;
                count++;
            }
        }
        return count == 1 ? match : null;
    }

    static Method findMasterSetImageMethod(Class<?> irCls) {
        if (irCls == null) return null;
        Method match = null;
        int count = 0;
        for (Method m : irCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length != 11) continue;
            if (!p[0].isPrimitive() && p[1] == String.class
                    && p[2] == p[0] && p[3] == String.class
                    && p[4] == p[0] && p[5] == String.class
                    && p[6] == Drawable.class && p[7] == long.class
                    && p[8] == String.class && p[9] == Object.class && p[10] == int.class) {
                match = m;
                count++;
            }
        }
        return count == 1 ? match : null;
    }

    static Method findDrawCanvasMethod(Class<?> irCls) {
        if (irCls == null) return null;
        // Prefer the core non-inlined draw(Canvas, BackgroundThreadDrawHolder, ...) method
        // (R8 inlines the 6-insn 1-arg draw(Canvas) wrapper directly into BackupImageView#onDraw).
        Method bestCore = null;
        int bestCoreArity = -1;
        int bestCoreCount = 0;
        Method singleArg = null;
        int singleArgCount = 0;
        for (Method m : irCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != boolean.class) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 0 || p[0] != Canvas.class) continue;
            if (p.length == 1) {
                singleArg = m;
                singleArgCount++;
            } else if (!p[1].isPrimitive()) {
                if (p.length > bestCoreArity) {
                    bestCore = m;
                    bestCoreArity = p.length;
                    bestCoreCount = 1;
                } else if (p.length == bestCoreArity) {
                    bestCoreCount++;
                }
            }
        }
        if (bestCoreCount == 1 && bestCore != null) return bestCore;
        return singleArgCount == 1 ? singleArg : null;
    }

    private static boolean isAvatarDrawable(Object obj) {
        if (!(obj instanceof Drawable)) return false;
        Class<?> adCls = cachedAvatarDrawableClass;
        if (adCls != null && adCls.isInstance(obj)) return true;
        if (obj.getClass().getName().endsWith("AvatarDrawable")) {
            cachedAvatarDrawableClass = obj.getClass();
            return true;
        }
        return false;
    }

    private static long extractDialogIdFromEntity(Object entity) {
        if (entity == null) return 0L;
        if (isUserInstance(entity)) {
            UserFieldSet fs = getUserFields(entity.getClass());
            long uid = readLongField(entity, fs.id);
            return uid > 0L ? uid : 0L;
        }
        if (isChatInstance(entity)) {
            ChatFieldSet fs = getChatFields(entity.getClass());
            long cid = readLongField(entity, fs.id);
            return cid > 0L ? -cid : 0L;
        }
        return 0L;
    }

    // -------------------------------------------------------------------------
    // 3. User & Group/Channel Profiles (Dedicated Pill Strip below Name/Status)
    // -------------------------------------------------------------------------

    private static final class ProfileStripHost {
        WeakReference<PeerBadgeStripView> stripRef;
        int lastExtraPx;
    }

    private static void hookProfileActivity() {
        Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        if (profileCls == null) return;

        // Reserve a clean dynamic native header slot below Name/Online matching the wrapped pill rows
        String headerHeightName = Obfuscate.getMethodName("ProfileActivity", "getHeaderOnlyExtraHeight");
        Method headerHeightMethod = ReflectHelper.findMethodExactIfExists(profileCls, headerHeightName);
        if (headerHeightMethod == null && !"getHeaderOnlyExtraHeight".equals(headerHeightName)) {
            headerHeightMethod = ReflectHelper.findMethodExactIfExists(profileCls, "getHeaderOnlyExtraHeight");
        }
        if (headerHeightMethod != null && headerHeightMethod.getReturnType() == int.class) {
            HMethod.hookMethod(headerHeightMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null || !(param.getResult() instanceof Integer)) return;
                    Config cfg = PeerBadgesConfig.getCached();
                    if (!cfg.hasAnyActiveWork() || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_PROFILE)) {
                        return;
                    }
                    List<ResolvedBadge> pills = resolveProfilePillsForProfile(param.thisObject, cfg);
                    if (pills.isEmpty()) return;

                    float density = resolveProfileDensity(param.thisObject);
                    float availW = resolveProfileWidthPx(param.thisObject, density);
                    int rows = measureProfileStripRowCount(pills, availW, density);
                    int extraPx = Math.round(computeProfileStripExtraHeightDp(rows) * density);
                    int orig = (Integer) param.getResult();
                    param.setResult(orig + extraPx);
                }
            });
        }

        HMethod.hookMethod(profileCls,
                Obfuscate.getMethodName("ProfileActivity", "updateProfileData"),
                ArgsResolver.merge("updateProfileData", new Class[]{boolean.class},
                        new BaseMethodHook() {
                            @Override
                            protected void afterMethod(MethodHookParam param) {
                                applyToProfile(param.thisObject);
                            }
                        })
        );

        String updateOnline = Obfuscate.getMethodName("ProfileActivity", "updateOnlineTextView");
        if (!hookProfileOnlineMethod(profileCls, updateOnline)) {
            if (!"updateOnlineText".equals(updateOnline) && hookProfileOnlineMethod(profileCls, "updateOnlineText")) {
                return;
            }
            if (!"updateOnlineTextView".equals(updateOnline)) {
                hookProfileOnlineMethod(profileCls, "updateOnlineTextView");
            }
        }
    }

    private static boolean hookProfileOnlineMethod(Class<?> profileCls, String methodName) {
        if (profileCls == null || methodName == null) return false;
        if (ReflectHelper.findMethodExactIfExists(profileCls, methodName) != null) {
            HMethod.hookMethod(profileCls, methodName, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    applyToProfile(param.thisObject);
                }
            });
            return true;
        }
        if (ReflectHelper.findMethodExactIfExists(profileCls, methodName, boolean.class) != null) {
            HMethod.hookMethod(profileCls, methodName, boolean.class, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    applyToProfile(param.thisObject);
                }
            });
            return true;
        }
        return false;
    }

    private static ProfileStripHost getOrCreateProfileHost(Object profileObj) {
        synchronized (LIVE_PROFILES) {
            ProfileStripHost host = LIVE_PROFILES.get(profileObj);
            if (host == null) {
                host = new ProfileStripHost();
                LIVE_PROFILES.put(profileObj, host);
            }
            return host;
        }
    }

    private static List<ResolvedBadge> resolveProfilePillsForProfile(Object profileObj, Config cfg) {
        if (profileObj == null || cfg == null
                || !cfg.hasAnyActiveWork()
                || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_PROFILE)) {
            return Collections.emptyList();
        }
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            long userId = pa.getUserId();
            long chatId = pa.getChatId();
            PeerSnapshot snap = null;
            if (userId > 0L) {
                snap = extractSnapshotByDialogId(userId, cfg, true);
            } else if (chatId > 0L) {
                snap = extractSnapshotByDialogId(-chatId, cfg, true);
            }
            if (snap != null) {
                return PeerBadgeResolver.resolveProfilePills(cfg, snap);
            }
        } catch (Throwable ignored) {}
        return Collections.emptyList();
    }

    private static float resolveProfileWidthPx(Object profileObj, float density) {
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            View v = firstNonNullView(pa.getNameTextView());
            if (v == null) v = firstNonNullView(pa.getOnlineTextView());
            if (v != null && v.getParent() instanceof ViewGroup) {
                int pw = ((ViewGroup) v.getParent()).getWidth();
                if (pw > 0) return pw;
            }
            if (v != null && v.getResources() != null) {
                int dw = v.getResources().getDisplayMetrics().widthPixels;
                if (dw > 0) return dw;
            }
        } catch (Throwable ignored) {}
        Context ctx = ApplicationLoaderHook.getApplicationContext();
        if (ctx != null && ctx.getResources() != null) {
            int dw = ctx.getResources().getDisplayMetrics().widthPixels;
            if (dw > 0) return dw;
        }
        return 360f * density;
    }

    private static int measureProfileStripRowCount(List<ResolvedBadge> pills, float containerWidthPx, float density) {
        if (pills == null || pills.isEmpty()) return 0;
        Paint p = BadgePaints.PILL_MEASURE;
        p.setTextSize(PROFILE_STRIP_TEXT_DP * density);
        float[] widths = new float[pills.size()];
        for (int i = 0, n = pills.size(); i < n; i++) {
            String lbl = PeerBadgeResolver.resolveDisplayLabel(pills.get(i), Translator::get);
            widths[i] = measurePillWidthPx(p, lbl, density);
        }
        float maxRowW = Math.max(1f, containerWidthPx - 2f * PROFILE_STRIP_SIDE_INSET_DP * density);
        return computeWrappedRowLayout(widths, maxRowW, PROFILE_STRIP_PILL_GAP_DP * density).rowCount;
    }

    private static float measurePillWidthPx(Paint textPaint, String label, float density) {
        if (label == null || label.isEmpty()) {
            return 22f * density;
        }
        float tw = textPaint.measureText(label);
        return (PROFILE_STRIP_PAD_LEFT_DP + PROFILE_STRIP_ICON_DP + PROFILE_STRIP_ICON_GAP_DP
                + PROFILE_STRIP_PAD_RIGHT_DP) * density + tw;
    }

    private static float resolveProfileDensity(Object profileObj) {
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            View v = firstNonNullView(pa.getNameTextView());
            if (v == null) v = firstNonNullView(pa.getOnlineTextView());
            if (v != null) return resolveDensity(v);
        } catch (Throwable ignored) {}
        return resolveDensity(null);
    }

    private static View firstNonNullView(Object[] views) {
        if (views == null) return null;
        for (int i = views.length - 1; i >= 0; i--) {
            if (views[i] instanceof View) return (View) views[i];
        }
        return null;
    }

    private static void applyToProfile(Object profileObj) {
        if (profileObj == null || Boolean.TRUE.equals(IN_PROFILE_APPLY.get())) return;
        ProfileStripHost host = getOrCreateProfileHost(profileObj);
        IN_PROFILE_APPLY.set(Boolean.TRUE);
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            View nameView = firstNonNullView(pa.getNameTextView());
            View onlineView = firstNonNullView(pa.getOnlineTextView());
            View anchorParentCandidate = onlineView != null ? onlineView : nameView;
            if (anchorParentCandidate == null || !(anchorParentCandidate.getParent() instanceof ViewGroup)) {
                return;
            }
            ViewGroup contentView = (ViewGroup) anchorParentCandidate.getParent();
            PROFILE_HEADER_CONTAINERS.put(contentView, Boolean.TRUE);

            Config cfg = PeerBadgesConfig.getCached();
            List<ResolvedBadge> pills = resolveProfilePillsForProfile(profileObj, cfg);
            float density = resolveDensity(contentView);
            float availW = contentView.getWidth() > 0
                    ? contentView.getWidth()
                    : resolveProfileWidthPx(profileObj, density);
            int rows = measureProfileStripRowCount(pills, availW, density);
            int extraPx = Math.round(computeProfileStripExtraHeightDp(rows) * density);
            int stripHeightPx = Math.round(computeProfileStripHeightDp(rows) * density);
            boolean extraChanged = (host.lastExtraPx != extraPx);
            host.lastExtraPx = extraPx;

            PeerBadgeStripView strip = host.stripRef != null ? host.stripRef.get() : null;
            if (strip != null && strip.getParent() != contentView) {
                if (strip.getParent() instanceof ViewGroup) {
                    ((ViewGroup) strip.getParent()).removeView(strip);
                }
                strip = null;
            }

            if (rows <= 0) {
                if (strip != null) {
                    strip.setPills(Collections.emptyList());
                    strip.setVisibility(View.GONE);
                }
                if (extraChanged) {
                    pa.needLayout(false);
                    contentView.requestLayout();
                }
                return;
            }

            if (strip == null) {
                strip = new PeerBadgeStripView(contentView.getContext(), density);
                strip.setAnchorViews(contentView, nameView, onlineView);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, stripHeightPx);
                int insertIdx = computeStripInsertIndex(contentView, nameView, onlineView);
                contentView.addView(strip, insertIdx, lp);
                host.stripRef = new WeakReference<>(strip);
            } else {
                strip.setAnchorViews(contentView, nameView, onlineView);
                ViewGroup.LayoutParams lp = strip.getLayoutParams();
                if (lp != null && lp.height != stripHeightPx) {
                    lp.height = stripHeightPx;
                    strip.setLayoutParams(lp);
                }
            }

            strip.setPills(pills);
            strip.syncPosition();

            if (extraChanged) {
                pa.needLayout(false);
                contentView.requestLayout();
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            IN_PROFILE_APPLY.remove();
        }
    }

    private static int computeStripInsertIndex(ViewGroup parent, View nameView, View onlineView) {
        int nameIdx = nameView != null ? parent.indexOfChild(nameView) : -1;
        int onlineIdx = onlineView != null ? parent.indexOfChild(onlineView) : -1;
        int topAnchor = Math.max(nameIdx, onlineIdx);
        if (topAnchor >= 0) {
            return Math.min(parent.getChildCount(), topAnchor + 1);
        }
        return parent.getChildCount();
    }

    // -------------------------------------------------------------------------
    // Snapshot extraction (User / UserFull / Chat / TeleVip local state)
    // -------------------------------------------------------------------------

    private static PeerSnapshot extractSnapshotByDialogId(long dialogId, Config cfg, boolean forProfile) {
        MessagesController mc = MessagesController.getMessagesController();
        return extractSnapshotByDialogId(mc, dialogId, cfg, forProfile);
    }

    private static PeerSnapshot extractSnapshotByDialogId(
            MessagesController mc, long dialogId, Config cfg, boolean forProfile) {
        if (mc == null || dialogId == 0L) return null;
        // Skip encrypted secret chats (1L << 61) and other high-bit synthetic dialog IDs
        if (dialogId > 0L && !isPlainUserDialogId(dialogId)) {
            return null;
        }
        if (dialogId > 0L) {
            Object user = mc.getUser(dialogId);
            return user != null ? extractUserSnapshot(mc, user, dialogId, cfg, forProfile) : null;
        } else {
            long chatId = Math.abs(dialogId);
            Object chat = mc.getChat(chatId);
            return chat != null ? extractChatSnapshot(chat, chatId, dialogId, cfg, forProfile) : null;
        }
    }

    private static PeerSnapshot extractUserSnapshot(
            MessagesController mc, Object user, long userId, Config cfg, boolean forProfile) {
        UserFieldSet fs = getUserFields(user.getClass());
        PeerSnapshot s = new PeerSnapshot();
        s.isChat = false;
        s.peerId = userId > 0L ? userId : readLongField(user, fs.id);
        s.dialogId = s.peerId;

        s.mutualContact = readBoolField(user, fs.mutualContact);
        s.closeFriend = readBoolField(user, fs.closeFriend);
        s.bot = readBoolField(user, fs.bot);
        if (s.bot) {
            s.botCanEdit = readBoolField(user, fs.botCanEdit);
            if (forProfile) {
                s.botChatHistory = readBoolField(user, fs.botChatHistory);
                s.botNoChats = readBoolField(user, fs.botNoChats);
                s.botBusiness = readBoolField(user, fs.botBusiness);
                s.botInlineGeo = readBoolField(user, fs.botInlineGeo);
                s.botInline = readObjField(user, fs.botInlinePlaceholder) instanceof String;
                s.botForumView = readBoolField(user, fs.botForumView);
            }
        }
        s.deleted = readBoolField(user, fs.deleted);
        s.support = readBoolField(user, fs.support);

        boolean normalHuman = !s.bot && !s.deleted && !s.support;

        // Channel/group participant lists often hold min TL_user objects whose mutual_contact flag
        // is omitted on the wire. Consult ContactsController.contactsDict (SQLite-backed RAM map)
        // so contacts show accurate Mutual badges even right after a cold start.
        if (normalHuman && s.peerId > 0L && !s.mutualContact
                && cfg.isBadgeEnabled(PeerBadgeKind.MUTUAL_CONTACT)) {
            Object tlContact = lookupContactEntry(s.peerId);
            if (tlContact != null && readTlContactMutual(tlContact)) {
                s.mutualContact = true;
            }
        }
        if (forProfile) {
            s.restricted = readBoolField(user, fs.restricted);
            s.contactRequirePremium = readBoolField(user, fs.contactRequirePremium);
            s.paidStars = readLongField(user, fs.paidStars);
        }

        if (s.peerId > 0L && cfg.isBadgeEnabled(PeerBadgeKind.BLOCKED)) {
            s.blocked = MessageSnapshotExtractor.isPeerBlockedInTelegram(s.peerId);
        }

        boolean needUserFull = s.peerId > 0L && ((!s.blocked && cfg.isBadgeEnabled(PeerBadgeKind.BLOCKED))
                || (forProfile && normalHuman && (cfg.isBadgeEnabled(PeerBadgeKind.PRIVATE_RESTRICTIONS)
                || cfg.isBadgeEnabled(PeerBadgeKind.PREMIUM_REQUIRED))));
        if (needUserFull) {
            try {
                Object uf = mc.getUserFull(s.peerId);
                if (uf != null) {
                    UserFullFieldSet ufs = getUserFullFields(uf.getClass());
                    if (readBoolField(uf, ufs.blocked)) s.blocked = true;
                    if (forProfile) {
                        if (readBoolField(uf, ufs.contactRequirePremium)) s.contactRequirePremium = true;
                        s.noForwardsPeer = readBoolField(uf, ufs.noForwardsPeer);
                        s.voiceForbidden = readBoolField(uf, ufs.voiceForbidden);
                        s.readDatesPrivate = readBoolField(uf, ufs.readDatesPrivate);
                    }
                }
            } catch (Throwable ignored) {}
        }

        populateTeleVipLocalFlags(s, cfg, forProfile);
        return s;
    }

    private static PeerSnapshot extractChatSnapshot(
            Object chat, long chatId, long dialogId, Config cfg, boolean forProfile) {
        ChatFieldSet fs = getChatFields(chat.getClass());
        PeerSnapshot s = new PeerSnapshot();
        s.isChat = true;
        s.peerId = chatId > 0L ? chatId : readLongField(chat, fs.id);
        s.dialogId = dialogId != 0L ? dialogId : (s.peerId > 0L ? -s.peerId : 0L);

        s.creator = readBoolField(chat, fs.creator);
        s.admin = !s.creator && (hasActiveAdminRights(readObjField(chat, fs.adminRights)) || readBoolField(chat, fs.moderator));
        s.broadcast = readBoolField(chat, fs.broadcast);
        s.megagroup = readBoolField(chat, fs.megagroup);
        s.forum = readBoolField(chat, fs.forum);
        s.gigagroup = readBoolField(chat, fs.gigagroup);
        s.monoforum = readBoolField(chat, fs.monoforum);
        if (forProfile) {
            s.restricted = readBoolField(chat, fs.restricted);
            s.noForwards = readBoolField(chat, fs.noForwards);
            s.slowmodeEnabled = readBoolField(chat, fs.slowmodeEnabled);
            s.joinToSend = readBoolField(chat, fs.joinToSend);
            s.joinRequest = readBoolField(chat, fs.joinRequest);
            s.paidStars = readLongField(chat, fs.paidStars);
        }

        populateTeleVipLocalFlags(s, cfg, forProfile);
        return s;
    }

    private static void populateTeleVipLocalFlags(PeerSnapshot s, Config cfg, boolean forProfile) {
        boolean needShadow = cfg.isBadgeEnabled(PeerBadgeKind.SHADOW_BANNED);
        boolean needWhitelist = forProfile && cfg.isBadgeEnabled(PeerBadgeKind.FILTER_WHITELIST);
        if (!needShadow && !needWhitelist) return;

        MessageFilterConfig.State fst = MessageFilterConfig.getState();
        if (fst == null) return;
        if (needShadow && s.peerId > 0L) {
            long normPeer = MessageFilterConfig.normalizePeerId(s.peerId);
            s.shadowBanned = fst.isShadowBanned(normPeer);
        }
        if (needWhitelist && s.dialogId != 0L) {
            long normDialog = MessageFilterConfig.normalizeDialogId(s.dialogId);
            s.filterWhitelisted = fst.isChatWhitelisted(normDialog);
        }
    }

    // -------------------------------------------------------------------------
    // Vector Badge & Pill Rendering (shared with PeerBadgesSheet previews)
    // -------------------------------------------------------------------------

    private static void drawCornerBadge(
            Canvas canvas, ResolvedBadge badge,
            float avatarX, float avatarY, float avatarW,
            float boundsW, float boundsH, float density,
            boolean avatarOnRight, float alpha) {
        if (!isAlphaVisible(alpha) || badge == null) return;
        float avatarWidthDp = density > 0f ? (avatarW / density) : 50f;
        float diameter = computeBadgeDiameterDp(avatarWidthDp) * density;
        float radius = diameter * 0.5f;
        float cx = computeBadgeCenterX(avatarX, avatarW, radius, boundsW, avatarOnRight);
        float cy = computeBadgeCenterY(avatarY, radius, boundsH);

        int alphaInt = toPaintAlpha(alpha);
        float ringStroke = BADGE_RING_STROKE_DP * density;
        BadgePaints.FILL.setColor(badge.color);
        BadgePaints.FILL.setAlpha(alphaInt);
        BadgePaints.RING.setStrokeWidth(ringStroke);
        BadgePaints.RING.setColor(resolveIsLightTheme() ? RING_LIGHT : RING_DARK);
        BadgePaints.RING.setAlpha(alphaInt);

        canvas.drawCircle(cx, cy, radius, BadgePaints.FILL);
        canvas.drawCircle(cx, cy, radius - ringStroke * 0.5f, BadgePaints.RING);
        drawBadgeGlyph(canvas, badge.glyph, cx, cy, radius * 0.52f, 1.35f * density, Color.WHITE, alphaInt);
    }

    /**
     * Draws a crisp anti-aliased vector glyph centered at {@code (cx, cy)} with half-extent {@code r}.
     * Shared by avatar corner badges, profile pills, and {@code PeerBadgesSheet} previews.
     */
    public static void drawBadgeGlyph(
            Canvas canvas, Glyph glyph, float cx, float cy,
            float r, float strokeWidth, int color, int alphaInt) {
        if (canvas == null || glyph == null) return;
        Paint stroke = BadgePaints.ICON_STROKE;
        Paint fill = BadgePaints.ICON_FILL;
        Path path = BadgePaints.PATH;
        RectF rect = BadgePaints.TMP_RECT;

        stroke.setColor(color);
        stroke.setAlpha(alphaInt);
        stroke.setStrokeWidth(strokeWidth);
        fill.setColor(color);
        fill.setAlpha(alphaInt);
        path.reset();

        switch (glyph) {
            case MUTUAL_ARROWS: {
                float rowOff = r * 0.48f;
                float tip = r * 0.52f;
                float left = cx - r;
                float right = cx + r;
                float topY = cy - rowOff;
                float botY = cy + rowOff;
                path.moveTo(left, topY);
                path.lineTo(right, topY);
                path.moveTo(right - tip, topY - tip);
                path.lineTo(right, topY);
                path.lineTo(right - tip, topY + tip);
                path.moveTo(right, botY);
                path.lineTo(left, botY);
                path.moveTo(left + tip, botY - tip);
                path.lineTo(left, botY);
                path.lineTo(left + tip, botY + tip);
                canvas.drawPath(path, stroke);
                break;
            }
            case HEART: {
                path.moveTo(cx, cy - r * 0.36f);
                path.cubicTo(cx - r * 0.12f, cy - r * 0.98f, cx - r * 1.02f, cy - r * 0.94f, cx - r * 1.02f, cy - r * 0.24f);
                path.cubicTo(cx - r * 1.02f, cy + r * 0.34f, cx - r * 0.42f, cy + r * 0.64f, cx, cy + r * 0.94f);
                path.cubicTo(cx + r * 0.42f, cy + r * 0.64f, cx + r * 1.02f, cy + r * 0.34f, cx + r * 1.02f, cy - r * 0.24f);
                path.cubicTo(cx + r * 1.02f, cy - r * 0.94f, cx + r * 0.12f, cy - r * 0.98f, cx, cy - r * 0.36f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case STAR: {
                float outer = r * 1.05f;
                float inner = r * 0.46f;
                for (int i = 0; i < 10; i++) {
                    double angle = Math.toRadians(-90.0 + i * 36.0);
                    float rad = (i % 2 == 0) ? outer : inner;
                    float px = cx + (float) (Math.cos(angle) * rad);
                    float py = cy + (float) (Math.sin(angle) * rad);
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case LOCK: {
                float bodyW = r * 1.48f;
                float bodyH = r * 1.06f;
                float bodyTop = cy - r * 0.08f;
                rect.set(cx - bodyW * 0.5f, bodyTop, cx + bodyW * 0.5f, bodyTop + bodyH);
                canvas.drawRoundRect(rect, r * 0.28f, r * 0.28f, fill);

                float shackleR = r * 0.44f;
                rect.set(cx - shackleR, bodyTop - shackleR * 1.55f, cx + shackleR, bodyTop + shackleR * 0.45f);
                stroke.setStrokeWidth(Math.max(strokeWidth * 0.95f, r * 0.28f));
                path.addArc(rect, 180f, 180f);
                canvas.drawPath(path, stroke);
                break;
            }
            case BLOCK: {
                float cr = r * 0.86f;
                canvas.drawCircle(cx, cy, cr, stroke);
                float d = cr * 0.68f;
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, stroke);
                break;
            }
            case EYE: {
                path.moveTo(cx - r, cy);
                path.quadTo(cx, cy - r * 1.05f, cx + r, cy);
                path.quadTo(cx, cy + r * 1.05f, cx - r, cy);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(cx, cy, r * 0.34f, fill);
                break;
            }
            case EYE_OFF: {
                path.moveTo(cx - r * 0.95f, cy);
                path.quadTo(cx, cy - r * 0.95f, cx + r * 0.95f, cy);
                path.quadTo(cx, cy + r * 0.95f, cx - r * 0.95f, cy);
                canvas.drawPath(path, stroke);
                canvas.drawCircle(cx, cy, r * 0.26f, fill);
                canvas.drawLine(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f, stroke);
                break;
            }
            case CROWN: {
                float baseY = cy + r * 0.68f;
                float topY = cy - r * 0.68f;
                float midY = cy + r * 0.05f;
                path.moveTo(cx - r * 0.92f, baseY);
                path.lineTo(cx - r * 0.98f, topY + r * 0.25f);
                path.lineTo(cx - r * 0.42f, midY);
                path.lineTo(cx, topY);
                path.lineTo(cx + r * 0.42f, midY);
                path.lineTo(cx + r * 0.98f, topY + r * 0.25f);
                path.lineTo(cx + r * 0.92f, baseY);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case SHIELD: {
                path.moveTo(cx, cy - r * 0.95f);
                path.lineTo(cx + r * 0.82f, cy - r * 0.56f);
                path.lineTo(cx + r * 0.72f, cy + r * 0.16f);
                path.quadTo(cx + r * 0.55f, cy + r * 0.72f, cx, cy + r * 0.98f);
                path.quadTo(cx - r * 0.55f, cy + r * 0.72f, cx - r * 0.72f, cy + r * 0.16f);
                path.lineTo(cx - r * 0.82f, cy - r * 0.56f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case CHECK_SHIELD: {
                stroke.setStrokeWidth(strokeWidth * 1.15f);
                path.moveTo(cx - r * 0.76f, cy + r * 0.04f);
                path.lineTo(cx - r * 0.18f, cy + r * 0.62f);
                path.lineTo(cx + r * 0.82f, cy - r * 0.56f);
                canvas.drawPath(path, stroke);
                break;
            }
            case CLOCK: {
                float cr = r * 0.88f;
                canvas.drawCircle(cx, cy, cr, stroke);
                path.moveTo(cx, cy - cr * 0.55f);
                path.lineTo(cx, cy);
                path.lineTo(cx + cr * 0.48f, cy + cr * 0.22f);
                canvas.drawPath(path, stroke);
                break;
            }
            case ALERT: {
                stroke.setStrokeWidth(Math.max(strokeWidth * 1.2f, r * 0.36f));
                canvas.drawLine(cx, cy - r * 0.76f, cx, cy + r * 0.16f, stroke);
                canvas.drawCircle(cx, cy + r * 0.68f, Math.max(strokeWidth * 0.65f, r * 0.22f), fill);
                break;
            }
            case DOOR: {
                float x0 = cx - r * 0.20f;
                float x1 = cx + r * 0.82f;
                float y0 = cy - r * 0.82f;
                float y1 = cy + r * 0.82f;
                path.moveTo(x0, y0);
                path.lineTo(x1, y0);
                path.lineTo(x1, y1);
                path.lineTo(x0, y1);
                path.moveTo(cx - r * 0.90f, cy);
                path.lineTo(cx + r * 0.36f, cy);
                path.moveTo(cx - r * 0.05f, cy - r * 0.42f);
                path.lineTo(cx + r * 0.38f, cy);
                path.lineTo(cx - r * 0.05f, cy + r * 0.42f);
                canvas.drawPath(path, stroke);
                break;
            }
            case MIC_OFF: {
                float mw = r * 0.56f;
                float mh = r * 1.05f;
                rect.set(cx - mw * 0.5f, cy - mh * 0.65f, cx + mw * 0.5f, cy + mh * 0.35f);
                canvas.drawRoundRect(rect, mw * 0.5f, mw * 0.5f, fill);
                canvas.drawLine(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f, stroke);
                break;
            }
            case BOT: {
                stroke.setStrokeWidth(strokeWidth * 0.88f);
                canvas.drawLine(cx, cy - r * 0.90f, cx, cy - r * 0.48f, stroke);
                float dotR = Math.max(strokeWidth * 0.46f, r * 0.16f);
                canvas.drawCircle(cx, cy - r * 0.92f, dotR, fill);
                rect.set(cx - r * 0.84f, cy - r * 0.48f, cx + r * 0.84f, cy + r * 0.78f);
                canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, stroke);
                float eyeY = cy + r * 0.14f;
                canvas.drawCircle(cx - r * 0.33f, eyeY, dotR, fill);
                canvas.drawCircle(cx + r * 0.33f, eyeY, dotR, fill);
                break;
            }
            case BRIEFCASE: {
                rect.set(cx - r * 0.88f, cy - r * 0.34f, cx + r * 0.88f, cy + r * 0.76f);
                canvas.drawRoundRect(rect, r * 0.24f, r * 0.24f, fill);
                stroke.setStrokeWidth(Math.max(strokeWidth * 0.88f, r * 0.22f));
                rect.set(cx - r * 0.38f, cy - r * 0.76f, cx + r * 0.38f, cy - r * 0.10f);
                path.addArc(rect, 180f, 180f);
                canvas.drawPath(path, stroke);
                break;
            }
            case LOCATION_PIN: {
                float pinCy = cy - r * 0.22f;
                float pinR = r * 0.62f;
                stroke.setStrokeWidth(strokeWidth * 0.90f);
                rect.set(cx - pinR, pinCy - pinR, cx + pinR, pinCy + pinR);
                path.addArc(rect, 150f, 240f);
                path.lineTo(cx, cy + r * 0.94f);
                path.close();
                canvas.drawPath(path, stroke);
                canvas.drawCircle(cx, pinCy, r * 0.22f, fill);
                break;
            }
            case BOLT: {
                path.moveTo(cx + r * 0.14f, cy - r * 0.94f);
                path.lineTo(cx - r * 0.72f, cy + r * 0.10f);
                path.lineTo(cx - r * 0.06f, cy + r * 0.10f);
                path.lineTo(cx - r * 0.18f, cy + r * 0.94f);
                path.lineTo(cx + r * 0.72f, cy - r * 0.10f);
                path.lineTo(cx + r * 0.06f, cy - r * 0.10f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case USER_OFF: {
                stroke.setStrokeWidth(strokeWidth * 0.88f);
                canvas.drawCircle(cx, cy - r * 0.36f, r * 0.30f, stroke);
                rect.set(cx - r * 0.66f, cy + r * 0.14f, cx + r * 0.66f, cy + r * 1.08f);
                path.addArc(rect, 180f, 180f);
                canvas.drawPath(path, stroke);
                stroke.setStrokeWidth(strokeWidth * 0.96f);
                canvas.drawLine(cx - r * 0.84f, cy - r * 0.84f, cx + r * 0.84f, cy + r * 0.84f, stroke);
                break;
            }
            case SUPPORT: {
                stroke.setStrokeWidth(strokeWidth * 0.86f);
                path.moveTo(cx, cy - r * 0.92f);
                path.lineTo(cx + r * 0.78f, cy - r * 0.56f);
                path.lineTo(cx + r * 0.68f, cy + r * 0.14f);
                path.quadTo(cx + r * 0.52f, cy + r * 0.68f, cx, cy + r * 0.92f);
                path.quadTo(cx - r * 0.52f, cy + r * 0.68f, cx - r * 0.68f, cy + r * 0.14f);
                path.lineTo(cx - r * 0.78f, cy - r * 0.56f);
                path.close();
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - r * 0.34f, cy + r * 0.04f);
                path.lineTo(cx - r * 0.06f, cy + r * 0.32f);
                path.lineTo(cx + r * 0.38f, cy - r * 0.24f);
                canvas.drawPath(path, stroke);
                break;
            }
            case CHANNEL: {
                path.moveTo(cx - r * 0.80f, cy - r * 0.24f);
                path.lineTo(cx + r * 0.68f, cy - r * 0.74f);
                path.lineTo(cx + r * 0.68f, cy + r * 0.54f);
                path.lineTo(cx - r * 0.80f, cy + r * 0.18f);
                path.close();
                canvas.drawPath(path, fill);
                stroke.setStrokeWidth(Math.max(strokeWidth * 1.05f, r * 0.26f));
                canvas.drawLine(cx - r * 0.44f, cy + r * 0.22f, cx - r * 0.26f, cy + r * 0.78f, stroke);
                break;
            }
            case GROUP: {
                canvas.drawCircle(cx + r * 0.40f, cy - r * 0.30f, r * 0.26f, fill);
                rect.set(cx - r * 0.02f, cy + r * 0.10f, cx + r * 0.86f, cy + r * 0.96f);
                path.addArc(rect, 180f, 180f);
                path.close();
                canvas.drawCircle(cx - r * 0.24f, cy - r * 0.38f, r * 0.32f, fill);
                rect.set(cx - r * 0.84f, cy + r * 0.08f, cx + r * 0.36f, cy + r * 1.08f);
                path.addArc(rect, 180f, 180f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
            case FORUM: {
                stroke.setStrokeWidth(strokeWidth * 0.92f);
                path.moveTo(cx - r * 0.24f, cy - r * 0.78f);
                path.lineTo(cx - r * 0.40f, cy + r * 0.78f);
                path.moveTo(cx + r * 0.40f, cy - r * 0.78f);
                path.lineTo(cx + r * 0.24f, cy + r * 0.78f);
                path.moveTo(cx - r * 0.76f, cy - r * 0.28f);
                path.lineTo(cx + r * 0.78f, cy - r * 0.28f);
                path.moveTo(cx - r * 0.78f, cy + r * 0.28f);
                path.lineTo(cx + r * 0.76f, cy + r * 0.28f);
                canvas.drawPath(path, stroke);
                break;
            }
            case DIRECT_CHAT: {
                rect.set(cx - r * 0.82f, cy - r * 0.70f, cx + r * 0.82f, cy + r * 0.38f);
                canvas.drawRoundRect(rect, r * 0.34f, r * 0.34f, fill);
                path.moveTo(cx - r * 0.56f, cy + r * 0.28f);
                path.lineTo(cx - r * 0.74f, cy + r * 0.82f);
                path.lineTo(cx - r * 0.06f, cy + r * 0.32f);
                path.close();
                canvas.drawPath(path, fill);
                break;
            }
        }
    }

    /**
     * Lightweight, touch-transparent centered multi-row flow-wrap pill bar placed directly beneath
     * the profile header Name &amp; Online status block. Displays an unlimited number of pills with
     * full labels wrapped cleanly onto centered rows, tracking scroll collapse and photo expand via
     * {@link ViewTreeObserver.OnPreDrawListener} with zero per-frame allocations.
     */
    private static final class PeerBadgeStripView extends View implements ViewTreeObserver.OnPreDrawListener {
        private final float density;
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float labelBaselineOffset;
        private final int[] locTmp = new int[2];
        private final float[] topBoundsTmp = new float[4];
        private final float[] anchorBoundsTmp = new float[4];

        private WeakReference<ViewGroup> parentRef;
        private WeakReference<View> nameRef;
        private WeakReference<View> onlineRef;
        private SimpleTextView onlineTextWrapper;
        private boolean preDrawRegistered = false;

        private List<ResolvedBadge> pills = Collections.emptyList();
        private String[] labels = new String[0];
        private float[] pillWidths = new float[0];
        private WrappedRowLayout cachedLayout;
        private int cachedLayoutWidth = -1;
        private int pillCount = 0;

        PeerBadgeStripView(Context ctx, float density) {
            super(ctx);
            this.density = density > 0f ? density : 1f;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);

            bgPaint.setStyle(Paint.Style.FILL);
            borderPaint.setStyle(Paint.Style.STROKE);
            borderPaint.setColor(PILL_BORDER_COLOR);
            borderPaint.setStrokeWidth(Math.max(1f, 0.75f * this.density));
            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(PROFILE_STRIP_TEXT_DP * this.density);
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            this.labelBaselineOffset = -(fm.ascent + fm.descent) * 0.5f;
        }

        void setAnchorViews(ViewGroup parent, View nameView, View onlineView) {
            ViewGroup prevParent = parentRef != null ? parentRef.get() : null;
            if (prevParent != parent && preDrawRegistered) {
                unregisterPreDraw(prevParent);
            }
            View prevOnline = onlineRef != null ? onlineRef.get() : null;
            if (prevOnline != onlineView) {
                onlineTextWrapper = onlineView != null ? new SimpleTextView(onlineView) : null;
            }
            parentRef = parent != null ? new WeakReference<>(parent) : null;
            nameRef = nameView != null ? new WeakReference<>(nameView) : null;
            onlineRef = onlineView != null ? new WeakReference<>(onlineView) : null;
            if (isAttachedToWindow() && pillCount > 0) {
                registerPreDraw();
            }
        }

        void setPills(List<ResolvedBadge> newPills) {
            if (newPills == null || newPills.isEmpty()) {
                this.pills = Collections.emptyList();
                this.pillCount = 0;
                this.cachedLayout = null;
                this.cachedLayoutWidth = -1;
                unregisterPreDraw(parentRef != null ? parentRef.get() : null);
                invalidate();
                return;
            }
            this.pills = newPills;
            int n = newPills.size();
            this.pillCount = n;
            if (labels.length < n) {
                labels = new String[n];
                pillWidths = new float[n];
            }
            for (int i = 0; i < n; i++) {
                String lbl = PeerBadgeResolver.resolveDisplayLabel(newPills.get(i), Translator::get);
                labels[i] = lbl != null ? lbl : "";
                pillWidths[i] = measurePillWidthPx(textPaint, labels[i], density);
            }
            this.cachedLayout = null;
            this.cachedLayoutWidth = -1;
            if (isAttachedToWindow()) {
                registerPreDraw();
            }
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != oldw && w > 0 && pillCount > 0) {
                cachedLayout = null;
                cachedLayoutWidth = -1;
                int expectedRows = ensureLayout(w).rowCount;
                int expectedH = Math.round(computeProfileStripHeightDp(expectedRows) * density);
                if (expectedH != h) {
                    refreshLiveViews();
                }
            }
        }

        private WrappedRowLayout ensureLayout(int widthPx) {
            if (cachedLayout != null && cachedLayoutWidth == widthPx) {
                return cachedLayout;
            }
            float maxRowW = Math.max(1f, widthPx - 2f * PROFILE_STRIP_SIDE_INSET_DP * density);
            cachedLayout = computeWrappedRowLayout(pillWidths, pillCount, maxRowW, PROFILE_STRIP_PILL_GAP_DP * density);
            cachedLayoutWidth = widthPx;
            return cachedLayout;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (pillCount > 0) {
                registerPreDraw();
            }
            syncPosition();
        }

        @Override
        protected void onDetachedFromWindow() {
            ViewGroup p = parentRef != null ? parentRef.get() : null;
            unregisterPreDraw(p);
            super.onDetachedFromWindow();
        }

        private void registerPreDraw() {
            if (preDrawRegistered) return;
            ViewGroup p = parentRef != null ? parentRef.get() : null;
            if (p == null) return;
            ViewTreeObserver vto = p.getViewTreeObserver();
            if (vto != null && vto.isAlive()) {
                vto.addOnPreDrawListener(this);
                preDrawRegistered = true;
            }
        }

        private void unregisterPreDraw(ViewGroup p) {
            if (!preDrawRegistered) return;
            preDrawRegistered = false;
            if (p == null) return;
            try {
                ViewTreeObserver vto = p.getViewTreeObserver();
                if (vto != null && vto.isAlive()) {
                    vto.removeOnPreDrawListener(this);
                }
            } catch (Throwable ignored) {}
        }

        @Override
        public boolean onPreDraw() {
            syncPosition();
            return true;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return false;
        }

        void syncPosition() {
            if (pillCount == 0) {
                if (getVisibility() != GONE) setVisibility(GONE);
                return;
            }
            ViewGroup parent = parentRef != null ? parentRef.get() : null;
            View nameView = nameRef != null ? nameRef.get() : null;
            View onlineView = onlineRef != null ? onlineRef.get() : null;
            if (parent == null || (nameView == null && onlineView == null)) {
                if (getVisibility() != GONE) setVisibility(GONE);
                return;
            }

            View anchor = isUsableOnlineAnchor(onlineView) ? onlineView : nameView;
            if (anchor == null || anchor.getHeight() <= 0) {
                if (getVisibility() != INVISIBLE) setVisibility(INVISIBLE);
                return;
            }

            View topRef = (nameView != null && nameView.getHeight() > 0) ? nameView : anchor;
            computeChildVisualBounds(topRef, topBoundsTmp);
            computeChildVisualBounds(anchor, anchorBoundsTmp);

            float effectiveStatusBar = resolveEffectiveStatusBarPx(parent);
            float alpha = computeProfileStripAlpha(
                    topBoundsTmp[1], effectiveStatusBar, density, anchor.getAlpha());

            if (!isAlphaVisible(alpha)) {
                if (getVisibility() != INVISIBLE) setVisibility(INVISIBLE);
                return;
            }
            if (getVisibility() != VISIBLE) setVisibility(VISIBLE);

            float targetY = anchorBoundsTmp[1] + anchorBoundsTmp[3] + PROFILE_STRIP_TOP_GAP_DP * density;
            if (getTranslationY() != targetY) setTranslationY(targetY);
            if (getAlpha() != alpha) setAlpha(alpha);

            float scale = 0.90f + 0.10f * alpha;
            float px = getWidth() * 0.5f;
            float py = getHeight() * 0.5f;
            if (getPivotX() != px) setPivotX(px);
            if (getPivotY() != py) setPivotY(py);
            if (getScaleX() != scale) setScaleX(scale);
            if (getScaleY() != scale) setScaleY(scale);
        }

        private boolean isUsableOnlineAnchor(View onlineView) {
            if (onlineView == null || onlineView.getVisibility() != VISIBLE || onlineView.getHeight() <= 0) {
                return false;
            }
            SimpleTextView wrapper = onlineTextWrapper;
            if (wrapper == null) return true;
            try {
                CharSequence txt = wrapper.getText();
                return !TextUtils.isEmpty(txt);
            } catch (Throwable ignored) {
                return true;
            }
        }

        private float resolveEffectiveStatusBarPx(ViewGroup parent) {
            float sb = 0f;
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    WindowInsets wi = parent.getRootWindowInsets();
                    if (wi != null) {
                        sb = wi.getSystemWindowInsetTop();
                    }
                }
                if (sb <= 0f) {
                    Resources res = parent.getResources();
                    int resId = res != null ? res.getIdentifier("status_bar_height", "dimen", "android") : 0;
                    if (resId > 0) sb = res.getDimensionPixelSize(resId);
                }
                parent.getLocationOnScreen(locTmp);
                return Math.max(0f, sb - locTmp[1]);
            } catch (Throwable ignored) {
                return 0f;
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (pillCount <= 0) return;
            int wInt = getWidth();
            float w = wInt;
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;

            WrappedRowLayout layout = ensureLayout(wInt);
            if (layout.rowCount <= 0) return;

            float padLeft = PROFILE_STRIP_PAD_LEFT_DP * density;
            float iconSize = PROFILE_STRIP_ICON_DP * density;
            float iconTextGap = PROFILE_STRIP_ICON_GAP_DP * density;
            float pillGap = PROFILE_STRIP_PILL_GAP_DP * density;
            float pillH = PROFILE_STRIP_PILL_HEIGHT_DP * density;
            float rowGap = PROFILE_STRIP_ROW_GAP_DP * density;
            float radius = pillH * 0.5f;
            float totalRowsH = layout.rowCount * pillH + (layout.rowCount - 1) * rowGap;
            float startY = Math.max(PROFILE_STRIP_VERT_PAD_DP * density, (h - totalRowsH) * 0.5f);

            int activeRow = -1;
            float curX = 0f;
            float top = 0f;
            float bottom = 0f;
            float centerY = 0f;
            float labelBaseline = 0f;

            for (int i = 0; i < pillCount; i++) {
                int r = layout.rowOfPill[i];
                if (r != activeRow) {
                    activeRow = r;
                    curX = Math.max(PROFILE_STRIP_SIDE_INSET_DP * density, (w - layout.rowWidths[r]) * 0.5f);
                    top = startY + r * (pillH + rowGap);
                    bottom = top + pillH;
                    centerY = top + pillH * 0.5f;
                    labelBaseline = centerY + labelBaselineOffset;
                }

                ResolvedBadge badge = pills.get(i);
                float pw = pillWidths[i];
                String lbl = labels[i];

                bgPaint.setColor(badge.color);
                canvas.drawRoundRect(curX, top, curX + pw, bottom, radius, radius, bgPaint);
                canvas.drawRoundRect(curX, top, curX + pw, bottom, radius, radius, borderPaint);

                if (lbl != null && !lbl.isEmpty()) {
                    float iconCx = curX + padLeft + iconSize * 0.5f;
                    drawBadgeGlyph(canvas, badge.glyph, iconCx, centerY,
                            iconSize * 0.44f, 1.3f * density, Color.WHITE, 255);
                    canvas.drawText(lbl, curX + padLeft + iconSize + iconTextGap, labelBaseline, textPaint);
                } else {
                    float iconCx = curX + pw * 0.5f;
                    drawBadgeGlyph(canvas, badge.glyph, iconCx, centerY,
                            iconSize * 0.46f, 1.3f * density, Color.WHITE, 255);
                }

                curX += pw + pillGap;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Geometry & math helpers (pure-Java, covered by unit tests)
    // -------------------------------------------------------------------------

    static final class WrappedRowLayout {
        final int rowCount;
        final int[] rowOfPill;
        final float[] rowWidths;

        WrappedRowLayout(int rowCount, int[] rowOfPill, float[] rowWidths) {
            this.rowCount = rowCount;
            this.rowOfPill = rowOfPill;
            this.rowWidths = rowWidths;
        }
    }

    static WrappedRowLayout computeWrappedRowLayout(float[] pillWidths, float maxRowWidth, float pillGap) {
        return computeWrappedRowLayout(pillWidths, pillWidths != null ? pillWidths.length : 0, maxRowWidth, pillGap);
    }

    static WrappedRowLayout computeWrappedRowLayout(float[] pillWidths, int count, float maxRowWidth, float pillGap) {
        if (pillWidths == null || count <= 0) {
            return new WrappedRowLayout(0, new int[0], new float[0]);
        }
        int n = Math.min(count, pillWidths.length);
        int[] rowOfPill = new int[n];
        float[] rowWidthsTmp = new float[n];
        float safeMax = maxRowWidth > 0f ? maxRowWidth : Float.MAX_VALUE;
        float safeGap = Math.max(0f, pillGap);

        int row = 0;
        float curW = 0f;
        int itemsInRow = 0;
        for (int i = 0; i < n; i++) {
            float pw = Math.max(0f, pillWidths[i]);
            if (itemsInRow > 0 && curW + safeGap + pw > safeMax) {
                rowWidthsTmp[row] = curW;
                row++;
                curW = pw;
                itemsInRow = 1;
            } else {
                curW = itemsInRow == 0 ? pw : (curW + safeGap + pw);
                itemsInRow++;
            }
            rowOfPill[i] = row;
        }
        rowWidthsTmp[row] = curW;
        int rowCount = row + 1;
        float[] rowWidths = new float[rowCount];
        System.arraycopy(rowWidthsTmp, 0, rowWidths, 0, rowCount);
        return new WrappedRowLayout(rowCount, rowOfPill, rowWidths);
    }

    static float computeProfileStripHeightDp(int rowCount) {
        if (rowCount <= 0) return 0f;
        return rowCount * PROFILE_STRIP_PILL_HEIGHT_DP
                + (rowCount - 1) * PROFILE_STRIP_ROW_GAP_DP
                + 2f * PROFILE_STRIP_VERT_PAD_DP;
    }

    static float computeProfileStripExtraHeightDp(int rowCount) {
        if (rowCount <= 0) return 0f;
        return PROFILE_STRIP_TOP_GAP_DP + computeProfileStripHeightDp(rowCount);
    }

    static float computeProfileStripAlpha(
            float nameVisualTopPx, float statusBarPx, float density, float anchorAlpha) {
        if (density <= 0f || !Float.isFinite(nameVisualTopPx) || !Float.isFinite(statusBarPx)) {
            return 0f;
        }
        float relTopDp = (nameVisualTopPx - statusBarPx) / density;
        float collapseFade = clamp01((relTopDp - PROFILE_STRIP_COLLAPSE_END_DP) / PROFILE_STRIP_COLLAPSE_SPAN_DP);
        float expandFade = clamp01((PROFILE_STRIP_EXPAND_START_DP + PROFILE_STRIP_EXPAND_SPAN_DP - relTopDp)
                / PROFILE_STRIP_EXPAND_SPAN_DP);
        return clamp01(collapseFade * expandFade * clamp01(anchorAlpha));
    }

    static float computeBadgeDiameterDp(float avatarWidthDp) {
        return avatarWidthDp <= BADGE_COMPACT_THRESHOLD_DP ? BADGE_COMPACT_DIAMETER_DP : BADGE_DIAMETER_DP;
    }

    static boolean isEligibleAvatarSize(float width, float height, float density) {
        if (density <= 0f) return false;
        float wDp = width / density;
        float hDp = height / density;
        return wDp >= AVATAR_MIN_DP && wDp <= AVATAR_MAX_DP
                && Math.abs(wDp - hDp) <= AVATAR_MAX_ASPECT_DIFF_DP;
    }

    static float computeBadgeCenterX(float avatarX, float avatarW, float badgeRadius,
                                     float canvasW, boolean avatarOnRight) {
        float cx = avatarOnRight
                ? (avatarX + badgeRadius * 0.85f)
                : (avatarX + avatarW - badgeRadius * 0.85f);
        float minX = badgeRadius + 1f;
        float maxX = Math.max(minX, canvasW - badgeRadius - 1f);
        return Math.max(minX, Math.min(cx, maxX));
    }

    static float computeBadgeCenterY(float avatarY, float badgeRadius, float canvasH) {
        float cy = avatarY + badgeRadius * 0.85f;
        float minY = badgeRadius + 1f;
        float maxY = Math.max(minY, canvasH - badgeRadius - 1f);
        return Math.max(minY, Math.min(cy, maxY));
    }

    static float[] computeVisualViewBounds(float left, float top, float width, float height,
                                           float translationX, float translationY,
                                           float scaleX, float scaleY,
                                           float pivotX, float pivotY) {
        float[] out = new float[4];
        computeVisualViewBounds(left, top, width, height, translationX, translationY,
                scaleX, scaleY, pivotX, pivotY, out);
        return out;
    }

    static void computeVisualViewBounds(float left, float top, float width, float height,
                                        float translationX, float translationY,
                                        float scaleX, float scaleY,
                                        float pivotX, float pivotY,
                                        float[] out) {
        float tx = Float.isFinite(translationX) ? translationX : 0f;
        float ty = Float.isFinite(translationY) ? translationY : 0f;
        float sx = Float.isFinite(scaleX) ? scaleX : 1f;
        float sy = Float.isFinite(scaleY) ? scaleY : 1f;
        float px = Float.isFinite(pivotX) ? pivotX : width * 0.5f;
        float py = Float.isFinite(pivotY) ? pivotY : height * 0.5f;

        float x0 = left + tx + px - px * sx;
        float x1 = left + tx + px + (width - px) * sx;
        float y0 = top + ty + py - py * sy;
        float y1 = top + ty + py + (height - py) * sy;

        out[0] = Math.min(x0, x1);
        out[1] = Math.min(y0, y1);
        out[2] = Math.abs(x1 - x0);
        out[3] = Math.abs(y1 - y0);
    }

    static boolean resolveAvatarOnRight(float avatarX, float avatarW, float boundsW, boolean isParentRtl) {
        if (boundsW <= 0f || boundsW <= avatarW * 1.5f) {
            return isParentRtl;
        }
        return (avatarX + avatarW * 0.5f) > (boundsW * 0.5f);
    }

    static final int BIND_KEEP = 0;
    static final int BIND_UPDATE = 1;
    static final int BIND_REMOVE = -1;

    static int decideMasterSetImageBinding(
            boolean hasAnyLocation,
            boolean hasThumb,
            boolean thumbIsAvatarDrawable,
            boolean hasParentObj,
            long parentDialogId) {
        if (!hasAnyLocation && !hasThumb) {
            return BIND_REMOVE;
        }
        if (parentDialogId != 0L) {
            return BIND_UPDATE;
        }
        if (thumbIsAvatarDrawable) {
            return BIND_KEEP;
        }
        if (hasThumb || hasParentObj) {
            return BIND_REMOVE;
        }
        return BIND_KEEP;
    }

    static boolean isPlainUserDialogId(long dialogId) {
        return dialogId > 0L && (dialogId >>> 56) == 0L;
    }

    private static long resolveActiveGroupChatId(View parentView) {
        if (parentView == null) return 0L;
        Class<?> rvCls = getRecyclerViewClass();
        if (rvCls == null || !rvCls.isInstance(parentView)) return 0L;
        ensureGroupAdminReflection();
        Class<?> caCls = cachedChatActivityClass;
        Field curChatF = chatActivityCurrentChatField;
        if (caCls == null || curChatF == null) return 0L;
        try {
            Class<?> pvCls = parentView.getClass();
            Field caField = RV_CHAT_ACTIVITY_FIELD_CACHE.get(pvCls);
            if (caField == null) {
                // ChatActivity's anonymous chatListView extends ChatActivityListView; both carry
                // synthetic this$0 fields of type ChatActivity pointing to the same outer instance.
                Field found = findFirstFieldOfType(pvCls, caCls);
                caField = found != null ? found : NO_FIELD_SENTINEL;
                RV_CHAT_ACTIVITY_FIELD_CACHE.putIfAbsent(pvCls, caField);
            }
            if (caField == NO_FIELD_SENTINEL) return 0L;
            Object chatActivity = caField.get(parentView);
            if (chatActivity == null) return 0L;
            Object currentChat = curChatF.get(chatActivity);
            if (currentChat == null || !isChatInstance(currentChat)) return 0L;
            long chatId = readLongField(currentChat, getChatFields(currentChat.getClass()).id);
            return chatId > 0L ? chatId : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static int lookupGroupMemberRole(MessagesController mc, long chatId, long userId) {
        if (mc == null || chatId <= 0L || userId <= 0L) return PeerBadgeResolver.GROUP_ROLE_NONE;
        ensureGroupAdminReflection();
        Object mcObj = mc.getMessagesControllerObject();
        if (mcObj == null) return PeerBadgeResolver.GROUP_ROLE_NONE;

        // 1. Supergroup admin cache: MessagesController.channelAdmins (LongSparseArray<LongSparseArray<ChannelParticipant>>)
        Field adminsF = mcChannelAdminsField;
        if (adminsF != null) {
            try {
                Object outerLsa = adminsF.get(mcObj);
                if (outerLsa != null) {
                    Method getM = resolveLongSparseArrayGet(outerLsa.getClass());
                    if (getM != null) {
                        Object innerLsa = getM.invoke(outerLsa, chatId);
                        if (innerLsa != null) {
                            Method innerGet = innerLsa.getClass() == outerLsa.getClass()
                                    ? getM : resolveLongSparseArrayGet(innerLsa.getClass());
                            if (innerGet != null) {
                                Object part = innerGet.invoke(innerLsa, userId);
                                if (part != null) {
                                    if (cachedChCreatorClass != null && cachedChCreatorClass.isInstance(part)) {
                                        return PeerBadgeResolver.GROUP_ROLE_OWNER;
                                    }
                                    if (cachedChAdminClass != null && cachedChAdminClass.isInstance(part)) {
                                        return PeerBadgeResolver.GROUP_ROLE_ADMIN;
                                    }
                                }
                            }
                            return PeerBadgeResolver.GROUP_ROLE_NONE;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 2. Basic group fallback: MessagesController.getChatFull(chatId).participants.participants
        try {
            Object chatFull = mc.getChatFull(chatId);
            if (chatFull == null) return PeerBadgeResolver.GROUP_ROLE_NONE;
            Field cfPartF = chatFullParticipantsField;
            if (cfPartF == null) {
                cfPartF = findAnyField(chatFull.getClass(), "TLRPC$ChatFull", "participants");
                if (cfPartF != null) chatFullParticipantsField = cfPartF;
            }
            Object cps = readObjField(chatFull, cfPartF);
            if (cps == null) return PeerBadgeResolver.GROUP_ROLE_NONE;
            Field listF = chatParticipantsListField;
            if (listF == null) {
                listF = findAnyField(cps.getClass(), "TLRPC$ChatParticipants", "participants");
                if (listF != null) chatParticipantsListField = listF;
            }
            Object listObj = readObjField(cps, listF);
            if (!(listObj instanceof List)) return PeerBadgeResolver.GROUP_ROLE_NONE;
            List<?> parts = (List<?>) listObj;
            for (int i = 0, n = parts.size(); i < n; i++) {
                Object p = parts.get(i);
                if (p == null) continue;
                Field uidF = chatParticipantUserIdField;
                if (uidF == null) {
                    uidF = findTypedField(p.getClass(), "TLRPC$ChatParticipant", "user_id", long.class);
                    if (uidF != null) chatParticipantUserIdField = uidF;
                }
                if (uidF != null && readLongField(p, uidF) == userId) {
                    if (cachedGrCreatorClass != null && cachedGrCreatorClass.isInstance(p)) {
                        return PeerBadgeResolver.GROUP_ROLE_OWNER;
                    }
                    if (cachedGrAdminClass != null && cachedGrAdminClass.isInstance(p)) {
                        return PeerBadgeResolver.GROUP_ROLE_ADMIN;
                    }
                    // Supergroup ChatFull wraps ChannelParticipant inside TL_chatChannelParticipant
                    Object wrapped = unwrapChannelParticipant(p, cachedChPartBaseClass);
                    if (wrapped != null) {
                        if (cachedChCreatorClass != null && cachedChCreatorClass.isInstance(wrapped)) {
                            return PeerBadgeResolver.GROUP_ROLE_OWNER;
                        }
                        if (cachedChAdminClass != null && cachedChAdminClass.isInstance(wrapped)) {
                            return PeerBadgeResolver.GROUP_ROLE_ADMIN;
                        }
                    }
                    return PeerBadgeResolver.GROUP_ROLE_NONE;
                }
            }
        } catch (Throwable ignored) {}
        return PeerBadgeResolver.GROUP_ROLE_NONE;
    }

    static Object unwrapChannelParticipant(Object chatParticipant, Class<?> chPartBaseClass) {
        if (chatParticipant == null) return null;
        Class<?> cls = chatParticipant.getClass();
        Field f = CHAT_CHANNEL_PARTICIPANT_CACHE.get(cls);
        if (f == null) {
            Field found = chPartBaseClass != null
                    ? findUniqueDeclaredFieldOfType(cls, "channelParticipant", chPartBaseClass)
                    : null;
            if (found == null) {
                Field named = ReflectHelper.findFieldIfExists(cls, "channelParticipant");
                if (named != null && !Modifier.isStatic(named.getModifiers())) {
                    named.setAccessible(true);
                    found = named;
                }
            }
            f = found != null ? found : NO_FIELD_SENTINEL;
            CHAT_CHANNEL_PARTICIPANT_CACHE.putIfAbsent(cls, f);
        }
        return f == NO_FIELD_SENTINEL ? null : readObjField(chatParticipant, f);
    }

    private static Method resolveLongSparseArrayGet(Class<?> lsaCls) {
        Method m = lsaGetMethod;
        if (m != null && m.getDeclaringClass().isAssignableFrom(lsaCls)) return m;
        String mapped = Obfuscate.getMethodName("LongSparseArray", "get");
        Method found = ReflectHelper.findMethodInHierarchy(lsaCls, mapped, false, long.class);
        if (found == null && !"get".equals(mapped)) {
            found = ReflectHelper.findMethodInHierarchy(lsaCls, "get", false, long.class);
        }
        if (found != null) {
            lsaGetMethod = found;
        }
        return found;
    }

    private static void ensureGroupAdminReflection() {
        if (groupAdminReflectionScanned) return;
        synchronized (PeerBadges.class) {
            if (groupAdminReflectionScanned) return;
            try {
                Class<?> caCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
                cachedChatActivityClass = caCls;
                if (caCls != null) {
                    chatActivityCurrentChatField = findAnyField(caCls, "ChatActivity", "currentChat");
                }
                Class<?> mcCls = ClassLoad.getClass(ClassNames.MESSAGES_CONTROLLER, Utils.classLoader, false);
                if (mcCls != null) {
                    mcChannelAdminsField = findAnyField(mcCls, "MessagesController", "channelAdmins");
                }
                cachedChCreatorClass = ClassLoad.getClass(ClassNames.TL_CHANNEL_PARTICIPANT_CREATOR, Utils.classLoader, false);
                cachedChAdminClass = ClassLoad.getClass(ClassNames.TL_CHANNEL_PARTICIPANT_ADMIN, Utils.classLoader, false);
                if (cachedChCreatorClass != null && cachedChCreatorClass.getSuperclass() != Object.class) {
                    cachedChPartBaseClass = cachedChCreatorClass.getSuperclass();
                } else if (cachedChAdminClass != null && cachedChAdminClass.getSuperclass() != Object.class) {
                    cachedChPartBaseClass = cachedChAdminClass.getSuperclass();
                }
                cachedGrCreatorClass = ClassLoad.getClass(ClassNames.TL_CHAT_PARTICIPANT_CREATOR, Utils.classLoader, false);
                cachedGrAdminClass = ClassLoad.getClass(ClassNames.TL_CHAT_PARTICIPANT_ADMIN, Utils.classLoader, false);
            } catch (Throwable ignored) {}
            groupAdminReflectionScanned = true;
        }
    }

    private static Object lookupContactEntry(long userId) {
        if (userId <= 0L) return null;
        ensureContactsControllerReflection();
        Method getInst = contactsGetInstanceMethod;
        Field dictF = contactsDictField;
        if (getInst == null || dictF == null) return null;
        try {
            Object cc = getInst.invoke(null, UserConfig.getSelectedAccount());
            if (cc == null) return null;
            Object dict = dictF.get(cc);
            if (dict instanceof Map) {
                return ((Map<?, ?>) dict).get(Long.valueOf(userId));
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void ensureContactsControllerReflection() {
        if (contactsControllerScanned) return;
        synchronized (PeerBadges.class) {
            if (contactsControllerScanned) return;
            try {
                Class<?> ccCls = ClassLoad.getClass(ClassNames.CONTACTS_CONTROLLER, Utils.classLoader, false);
                if (ccCls != null) {
                    String instName = Obfuscate.getMethodName("ContactsController", "getInstance");
                    Method m = ReflectHelper.findMethodExactIfExists(ccCls, instName, int.class);
                    if (m == null && !"getInstance".equals(instName)) {
                        m = ReflectHelper.findMethodExactIfExists(ccCls, "getInstance", int.class);
                    }
                    if (m != null && Modifier.isStatic(m.getModifiers())) {
                        m.setAccessible(true);
                        contactsGetInstanceMethod = m;
                    }
                    String dictName = Obfuscate.getFieldName("ContactsController", "contactsDict");
                    Field f = ReflectHelper.findFieldIfExists(ccCls, dictName);
                    if (f == null && !"contactsDict".equals(dictName)) {
                        f = ReflectHelper.findFieldIfExists(ccCls, "contactsDict");
                    }
                    if (f != null && !Modifier.isStatic(f.getModifiers())) {
                        f.setAccessible(true);
                        contactsDictField = f;
                    }
                }
            } catch (Throwable ignored) {}
            contactsControllerScanned = true;
        }
    }

    static boolean readTlContactMutual(Object tlContact) {
        if (tlContact == null) return false;
        Class<?> cls = tlContact.getClass();
        Field f = TL_CONTACT_MUTUAL_CACHE.get(cls);
        if (f == null) {
            Field found = findUniqueDeclaredFieldOfType(cls, "mutual", boolean.class);
            f = found != null ? found : NO_FIELD_SENTINEL;
            TL_CONTACT_MUTUAL_CACHE.putIfAbsent(cls, f);
        }
        if (f == NO_FIELD_SENTINEL) return false;
        try {
            return f.getBoolean(tlContact);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean hasActiveAdminRights(Object adminRights) {
        if (adminRights == null) return false;
        Class<?> cls = adminRights.getClass();
        Field flagsField = ADMIN_RIGHTS_FLAGS_CACHE.get(cls);
        if (flagsField == null) {
            Field found = findUniqueDeclaredFieldOfType(cls, "flags", int.class);
            flagsField = found != null ? found : NO_FIELD_SENTINEL;
            ADMIN_RIGHTS_FLAGS_CACHE.putIfAbsent(cls, flagsField);
        }
        if (flagsField == NO_FIELD_SENTINEL) {
            return true;
        }
        try {
            return flagsField.getInt(adminRights) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Field resolveNoFieldSentinel() {
        try {
            return PeerBadges.class.getDeclaredField("initialized");
        } catch (Throwable t) {
            return null;
        }
    }

    static long resolveOriginalDialogId(long argDialogId, Long beforeHookId, Long disableStoriesOrigId) {
        if (argDialogId != 0L) return argDialogId;
        if (beforeHookId != null && beforeHookId != 0L) return beforeHookId;
        if (disableStoriesOrigId != null && disableStoriesOrigId != 0L) return disableStoriesOrigId;
        return 0L;
    }

    static float combineAlpha(float a, float b) {
        return clamp01(a) * clamp01(b);
    }

    static boolean isAlphaVisible(float alpha) {
        return Float.isFinite(alpha) && alpha > MIN_VISIBLE_ALPHA;
    }

    static int toPaintAlpha(float alpha) {
        return Math.round(clamp01(alpha) * 255f);
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v) || v <= 0f) return 0f;
        return Math.min(1f, v);
    }

    static Field findFirstFieldOfType(Class<?> cls, Class<?> exactType) {
        if (cls == null || exactType == null) return null;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == exactType) {
                    f.setAccessible(true);
                    return f;
                }
            }
        }
        return null;
    }

    /**
     * Locates a field by {@code preferredName} (if present), or falls back to the unique non-static
     * field of {@code exactType} declared directly on {@code cls} (avoiding inherited base fields
     * such as {@code TLObject.disableFree} / {@code TLObject.networkType}).
     */
    static Field findUniqueDeclaredFieldOfType(Class<?> cls, String preferredName, Class<?> exactType) {
        if (cls == null || exactType == null) return null;
        if (preferredName != null) {
            Field named = ReflectHelper.findFieldIfExists(cls, preferredName);
            if (named != null && !Modifier.isStatic(named.getModifiers()) && named.getType() == exactType) {
                named.setAccessible(true);
                return named;
            }
        }
        Field unique = null;
        int matches = 0;
        for (Field f : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && f.getType() == exactType) {
                unique = f;
                matches++;
                if (matches > 1) return null;
            }
        }
        if (matches == 1 && unique != null) {
            unique.setAccessible(true);
            return unique;
        }
        return null;
    }

    static Field findUniqueFieldOfType(Class<?> cls, String preferredName, Class<?> exactType) {
        if (cls == null || exactType == null) return null;
        if (preferredName != null) {
            Field named = ReflectHelper.findFieldIfExists(cls, preferredName);
            if (named != null && !Modifier.isStatic(named.getModifiers()) && named.getType() == exactType) {
                named.setAccessible(true);
                return named;
            }
        }
        Field unique = null;
        int matches = 0;
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == exactType) {
                    unique = f;
                    matches++;
                    if (matches > 1) return null;
                }
            }
        }
        if (matches == 1 && unique != null) {
            unique.setAccessible(true);
            return unique;
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // View hierarchy & reflection utilities
    // -------------------------------------------------------------------------

    private static boolean resolveIsLightTheme() {
        long now = System.currentTimeMillis();
        if (now - lastThemeCheckMs > THEME_CACHE_TTL_MS) {
            cachedIsLightTheme = Theme.isLight();
            lastThemeCheckMs = now;
        }
        return cachedIsLightTheme;
    }

    private static void computeChildVisualBounds(View child, float[] out) {
        computeVisualViewBounds(
                child.getLeft(), child.getTop(), child.getWidth(), child.getHeight(),
                child.getTranslationX(), child.getTranslationY(),
                child.getScaleX(), child.getScaleY(),
                child.getPivotX(), child.getPivotY(),
                out);
    }

    private static Class<?> getChatMessageCellClass() {
        Class<?> c = cachedChatMessageCellClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL, Utils.classLoader, false);
            cachedChatMessageCellClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    private static Class<?> getRecyclerViewClass() {
        Class<?> c = cachedRecyclerViewClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.RECYCLER_VIEW, Utils.classLoader, false);
            cachedRecyclerViewClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    private static Class<?> getProfileActivityClass() {
        Class<?> c = cachedProfileActivityClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
            cachedProfileActivityClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    private static Class<?> getDialogStoriesCellClass() {
        Class<?> c = cachedDialogStoriesCellClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.DIALOG_STORIES_CELL, Utils.classLoader, false);
            cachedDialogStoriesCellClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    private static Class<?> getProfileStoriesViewClass() {
        Class<?> c = cachedProfileStoriesViewClass;
        if (c == null) {
            c = ClassLoad.getClass(ClassNames.PROFILE_STORIES_VIEW, Utils.classLoader, false);
            cachedProfileStoriesViewClass = c != null ? c : CLASS_NOT_FOUND;
        }
        return c == CLASS_NOT_FOUND ? null : c;
    }

    private static Class<?> getUserClass() {
        Class<?> uc = cachedUserClass;
        if (uc == null) {
            uc = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            cachedUserClass = uc != null ? uc : CLASS_NOT_FOUND;
        }
        return uc == CLASS_NOT_FOUND ? null : uc;
    }

    private static Class<?> getChatClass() {
        Class<?> cc = cachedChatClass;
        if (cc == null) {
            cc = ClassLoad.getClass(ClassNames.TLRPC_CHAT, Utils.classLoader, false);
            cachedChatClass = cc != null ? cc : CLASS_NOT_FOUND;
        }
        return cc == CLASS_NOT_FOUND ? null : cc;
    }

    private static boolean isUserInstance(Object obj) {
        Class<?> uc = getUserClass();
        return obj != null && uc != null && uc.isInstance(obj);
    }

    private static boolean isChatInstance(Object obj) {
        Class<?> cc = getChatClass();
        return obj != null && cc != null && cc.isInstance(obj);
    }

    private static UserFieldSet getUserFields(Class<?> cls) {
        UserFieldSet fs = USER_FIELDS_CACHE.get(cls);
        if (fs != null) return fs;
        UserFieldSet created = new UserFieldSet(cls);
        USER_FIELDS_CACHE.putIfAbsent(cls, created);
        return created;
    }

    private static ChatFieldSet getChatFields(Class<?> cls) {
        ChatFieldSet fs = CHAT_FIELDS_CACHE.get(cls);
        if (fs != null) return fs;
        ChatFieldSet created = new ChatFieldSet(cls);
        CHAT_FIELDS_CACHE.putIfAbsent(cls, created);
        return created;
    }

    private static UserFullFieldSet getUserFullFields(Class<?> cls) {
        UserFullFieldSet fs = USER_FULL_FIELDS_CACHE.get(cls);
        if (fs != null) return fs;
        UserFullFieldSet created = new UserFullFieldSet(cls);
        USER_FULL_FIELDS_CACHE.putIfAbsent(cls, created);
        return created;
    }

    private static Field findTypedField(Class<?> cls, String owner, String key, Class<?> expectedType) {
        String mapped = Obfuscate.getFieldName(owner, key);
        Field f = ReflectHelper.findFieldIfExists(cls, mapped);
        if (f == null && !key.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(cls, key);
        }
        if (f != null && !Modifier.isStatic(f.getModifiers()) && f.getType() == expectedType) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static Field findAnyField(Class<?> cls, String owner, String key) {
        String mapped = Obfuscate.getFieldName(owner, key);
        Field f = ReflectHelper.findFieldIfExists(cls, mapped);
        if (f == null && !key.equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(cls, key);
        }
        if (f != null && !Modifier.isStatic(f.getModifiers())) {
            f.setAccessible(true);
            return f;
        }
        return null;
    }

    private static boolean readBoolField(Object obj, Field f) {
        if (obj == null || f == null) return false;
        try {
            return f.getBoolean(obj);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static long readLongField(Object obj, Field f) {
        if (obj == null || f == null) return 0L;
        try {
            return f.getLong(obj);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static Object readObjField(Object obj, Field f) {
        if (obj == null || f == null) return null;
        try {
            return f.get(obj);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isDialogStoriesCell(Object params, boolean hasIsDsc, String isDscField) {
        if (!hasIsDsc || params == null) return false;
        try {
            return ReflectHelper.getBooleanField(params, isDscField);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void ensureImageReceiverReflection(Object ir) {
        if (imageReceiverScanned || ir == null) return;
        synchronized (PeerBadges.class) {
            if (imageReceiverScanned) return;
            Class<?> irCls = ClassLoad.getClass(ClassNames.IMAGE_RECEIVER, Utils.classLoader, false);
            if (irCls == null) irCls = ir.getClass();

            imgXField = findTypedField(irCls, "ImageReceiver", "imageX", float.class);
            imgYField = findTypedField(irCls, "ImageReceiver", "imageY", float.class);
            imgWField = findTypedField(irCls, "ImageReceiver", "imageW", float.class);
            imgHField = findTypedField(irCls, "ImageReceiver", "imageH", float.class);

            String pvMapped = Obfuscate.getFieldName("ImageReceiver", "parentView");
            imgParentViewField = findUniqueFieldOfType(irCls, pvMapped, View.class);
            if (imgParentViewField == null && !"parentView".equals(pvMapped)) {
                imgParentViewField = findUniqueFieldOfType(irCls, "parentView", View.class);
            }

            imgVisibleField = findTypedField(irCls, "ImageReceiver", "isVisible", boolean.class);
            Field alphaField = ReflectHelper.findFieldIfExists(irCls, "overrideAlpha");
            if (alphaField != null && !Modifier.isStatic(alphaField.getModifiers())
                    && alphaField.getType() == float.class) {
                alphaField.setAccessible(true);
                imgAlphaField = alphaField;
            }

            imgGetXMethod = ReflectHelper.findMethodInHierarchy(irCls, "getImageX");
            imgGetYMethod = ReflectHelper.findMethodInHierarchy(irCls, "getImageY");
            imgGetWMethod = ReflectHelper.findMethodInHierarchy(irCls, "getImageWidth");
            imgGetHMethod = ReflectHelper.findMethodInHierarchy(irCls, "getImageHeight");

            Method getPv = ReflectHelper.findMethodInHierarchy(irCls, "getParentView");
            if (getPv != null && getPv.getParameterCount() == 0 && View.class.isAssignableFrom(getPv.getReturnType())) {
                imgGetParentViewMethod = getPv;
            }
            Method getVis = ReflectHelper.findMethodInHierarchy(irCls, "getVisible");
            if (getVis != null && getVis.getParameterCount() == 0 && getVis.getReturnType() == boolean.class) {
                imgGetVisibleMethod = getVis;
            }
            Method getAlpha = ReflectHelper.findMethodInHierarchy(irCls, "getAlpha");
            if (getAlpha != null && getAlpha.getParameterCount() == 0 && getAlpha.getReturnType() == float.class) {
                imgGetAlphaMethod = getAlpha;
            }
            imageReceiverScanned = true;
        }
    }

    private static void ensureParamsReflection(Class<?> paramsCls) {
        if (paramsReflectionScanned || paramsCls == null) return;
        synchronized (PeerBadges.class) {
            if (paramsReflectionScanned) return;
            paramsOrigRectField = findUniqueFieldOfType(paramsCls, "originalAvatarRect", RectF.class);
            Field alphaF = ReflectHelper.findFieldIfExists(paramsCls, "alpha");
            if (alphaF != null && !Modifier.isStatic(alphaF.getModifiers()) && alphaF.getType() == float.class) {
                alphaF.setAccessible(true);
                paramsAlphaField = alphaF;
            }
            paramsReflectionScanned = true;
        }
    }

    private static View readImageReceiverParentView(Object ir) {
        try {
            if (imgParentViewField != null) {
                Object v = imgParentViewField.get(ir);
                if (v instanceof View) return (View) v;
            }
            if (imgGetParentViewMethod != null) {
                Object v = imgGetParentViewMethod.invoke(ir);
                if (v instanceof View) return (View) v;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean isImageReceiverVisible(Object ir) {
        try {
            if (imgVisibleField != null) return imgVisibleField.getBoolean(ir);
            if (imgGetVisibleMethod != null) {
                Object v = imgGetVisibleMethod.invoke(ir);
                if (v instanceof Boolean) return (Boolean) v;
            }
        } catch (Throwable ignored) {}
        return true;
    }

    private static float readImageReceiverAlpha(Object ir) {
        try {
            if (imgAlphaField != null) return imgAlphaField.getFloat(ir);
            if (imgGetAlphaMethod != null) {
                Object v = imgGetAlphaMethod.invoke(ir);
                if (v instanceof Float) return (Float) v;
            }
        } catch (Throwable ignored) {}
        return 1f;
    }

    private static RectF readParamsOriginalRect(Object params) {
        if (params == null || paramsOrigRectField == null) return null;
        try {
            Object v = paramsOrigRectField.get(params);
            if (v instanceof RectF) return (RectF) v;
        } catch (Throwable ignored) {}
        return null;
    }

    private static float readParamsAlpha(Object params) {
        if (params == null || paramsAlphaField == null) return 1f;
        try {
            return paramsAlphaField.getFloat(params);
        } catch (Throwable ignored) {}
        return 1f;
    }

    private static float readFloat(Object target, Field field, Method getter) {
        try {
            if (field != null) return field.getFloat(target);
            if (getter != null) {
                Object res = getter.invoke(target);
                if (res instanceof Float) return (Float) res;
            }
        } catch (Throwable ignored) {}
        return 0f;
    }

    private static float resolveDensity(View v) {
        if (v != null && v.getResources() != null) {
            float d = v.getResources().getDisplayMetrics().density;
            if (d > 0f) return d;
        }
        Context ctx = ApplicationLoaderHook.getApplicationContext();
        if (ctx != null && ctx.getResources() != null) {
            float d = ctx.getResources().getDisplayMetrics().density;
            if (d > 0f) return d;
        }
        float d = Resources.getSystem().getDisplayMetrics().density;
        return d > 0f ? d : 3f;
    }
}
