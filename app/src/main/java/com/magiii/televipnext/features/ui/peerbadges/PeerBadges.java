package com.magiii.televipnext.features.ui.peerbadges;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.stories.DisableStories;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeRenderer.PeerBadgeStripView;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.AvatarContext;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.PeerSnapshot;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver.ResolvedBadge;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig.Config;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;

import com.magiii.televipnext.core.utils.MainThread;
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
 * Rendering and geometry math live in {@link PeerBadgeRenderer}; Telegram entity reflection,
 * snapshot extraction, and role lookups live in {@link PeerBadgeSnapshotExtractor}.
 */
public final class PeerBadges {

    private static final String EXTRA_ORIG_DIALOG_ID = "televipnext_peerbadge_orig_dialog_id";

    static final int BIND_KEEP = 0;
    static final int BIND_UPDATE = 1;
    static final int BIND_REMOVE = -1;

    private static final long AVATAR_BADGE_CACHE_TTL_MS = 15_000L;
    private static final int MAX_AVATAR_BADGE_CACHE = 128;

    private static volatile boolean initialized = false;
    private static volatile int badgeCacheGen = 1;
    private static volatile int profileHeaderGen = 1;
    private static volatile boolean hasOffMainPeerWrites = false;
    private static volatile Class<?> cachedAvatarDrawableClass;
    private static volatile boolean avatarDrawableClassChecked = false;
    private static volatile boolean hasProfileHeaderContainers = false;
    private static final ThreadLocal<Integer> STORY_DRAW_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Integer> SET_USER_OR_CHAT_DEPTH = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> IN_PROFILE_APPLY = new ThreadLocal<>();

    /** Maps bound ImageReceiver instances to their signed Telegram dialogId (+userId / -chatId). */
    private static final Map<Object, Long> IMAGE_RECEIVER_PEER_ID =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Lock-free UI-thread mirror of bound ImageReceiver peer IDs when no off-main writes occurred. */
    private static final WeakHashMap<Object, Long> MAIN_IMAGE_RECEIVER_PEER_ID = new WeakHashMap<>();

    private static final class CachedHostFlag {
        final WeakReference<ViewParent> parentRef;
        final int profileHeaderGen;
        final boolean excluded;

        CachedHostFlag(ViewParent parent, int profileHeaderGen, boolean excluded) {
            this.parentRef = parent != null ? new WeakReference<>(parent) : null;
            this.profileHeaderGen = profileHeaderGen;
            this.excluded = excluded;
        }
    }

    /** UI-thread cache for isExcludedAvatarHost keyed by (View, ViewParent, profileHeaderGen). */
    private static final WeakHashMap<View, CachedHostFlag> MAIN_EXCLUDED_HOST_CACHE = new WeakHashMap<>();

    private static void putPeerId(Object ir, long dialogId) {
        if (MainThread.isMainThread()) {
            MAIN_IMAGE_RECEIVER_PEER_ID.put(ir, dialogId);
            if (hasOffMainPeerWrites) {
                IMAGE_RECEIVER_PEER_ID.put(ir, dialogId);
            }
        } else {
            hasOffMainPeerWrites = true;
            IMAGE_RECEIVER_PEER_ID.put(ir, dialogId);
        }
    }

    private static void removePeerId(Object ir) {
        if (MainThread.isMainThread()) {
            MAIN_IMAGE_RECEIVER_PEER_ID.remove(ir);
            if (hasOffMainPeerWrites) {
                IMAGE_RECEIVER_PEER_ID.remove(ir);
            }
        } else {
            hasOffMainPeerWrites = true;
            IMAGE_RECEIVER_PEER_ID.remove(ir);
        }
    }

    private static Long getPeerId(Object ir) {
        if (MainThread.isMainThread()) {
            Long mainHit = MAIN_IMAGE_RECEIVER_PEER_ID.get(ir);
            if (mainHit != null || !hasOffMainPeerWrites) {
                return mainHit;
            }
        }
        return IMAGE_RECEIVER_PEER_ID.get(ir);
    }
    /** Weakly tracks recently badged avatar views for instant invalidation on Settings toggles. */
    private static final Map<View, Boolean> LIVE_AVATAR_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Main-thread fast-path generation tracker avoiding repeat LIVE_AVATAR_VIEWS lock acquisition per draw. */
    private static final WeakHashMap<View, Integer> RECENT_AVATAR_VIEW_GEN = new WeakHashMap<>();
    private static final Map<Object, ProfileStripHost> LIVE_PROFILES =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Tracks ProfileActivity header root containers so R8-flattened header avatars are excluded cleanly. */
    private static final Map<ViewGroup, Boolean> PROFILE_HEADER_CONTAINERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class CachedAvatarBadge {
        final ResolvedBadge badge;
        final int configGen;
        final long expiresAtMs;

        CachedAvatarBadge(ResolvedBadge badge, int configGen, long expiresAtMs) {
            this.badge = badge;
            this.configGen = configGen;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final class AvatarCacheKey {
        int account;
        long dialogId;
        long groupChatId;

        AvatarCacheKey(int account, long dialogId, long groupChatId) {
            this.account = account;
            this.dialogId = dialogId;
            this.groupChatId = groupChatId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof AvatarCacheKey)) return false;
            AvatarCacheKey other = (AvatarCacheKey) o;
            return account == other.account
                    && dialogId == other.dialogId
                    && groupChatId == other.groupChatId;
        }

        @Override
        public int hashCode() {
            int h = account;
            h = 31 * h + Long.hashCode(dialogId);
            h = 31 * h + Long.hashCode(groupChatId);
            return h;
        }
    }

    /** UI-thread bounded cache mapping (account, dialogId, groupChatId) -> resolved badge (including null). */
    private static final Map<AvatarCacheKey, CachedAvatarBadge> AVATAR_BADGE_CACHE =
            new LinkedHashMap<AvatarCacheKey, CachedAvatarBadge>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<AvatarCacheKey, CachedAvatarBadge> eldest) {
                    return size() > MAX_AVATAR_BADGE_CACHE;
                }
            };

    private static final AvatarCacheKey AVATAR_LOOKUP_KEY = new AvatarCacheKey(0, 0L, 0L);
    private static final PeerBadgeSnapshotExtractor.ActiveGroupContext MAIN_GROUP_CTX =
            new PeerBadgeSnapshotExtractor.ActiveGroupContext();

    private static final class ProfileStripHost {
        WeakReference<PeerBadgeStripView> stripRef;
        boolean dataUpdated;
        int lastAppliedExtraPx = 0;
        int cachedHeaderExtraPx = -1;
        int cachedHeaderGen = -1;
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
        badgeCacheGen++;
        PeerBadgeSnapshotExtractor.clearParticipantRoleCache();
        try {
            MainThread.post(() -> {
                AVATAR_BADGE_CACHE.clear();
                RECENT_AVATAR_VIEW_GEN.clear();
                MAIN_EXCLUDED_HOST_CACHE.clear();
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
            PeerBadgeSnapshotExtractor.ensureParamsReflection(paramsClass);
        }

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

                        PeerBadgeSnapshotExtractor.ensureImageReceiverReflection(imageReceiver);
                        if (paramsObj != null) {
                            PeerBadgeSnapshotExtractor.ensureParamsReflection(paramsObj.getClass());
                        }
                        View parentView = PeerBadgeSnapshotExtractor.readImageReceiverParentView(imageReceiver);
                        // Telegram passes AvatarStoryParams(true) (isStoryCell=true) for BOTH the top
                        // Story bar (DialogStoriesCell$StoryCell) AND ChatAvatarContainer (Chat Header).
                        // Story bar hosts are excluded via isDrawableAvatarHost -> isStoryBarHost;
                        // only fall back to the params flag when parentView cannot be resolved.
                        if (parentView == null && PeerBadgeSnapshotExtractor.isDialogStoriesCell(paramsObj)) {
                            return;
                        }
                        if (!isDrawableAvatarHost(parentView, imageReceiver)) return;

                        float alpha = PeerBadgeRenderer.combineAlpha(
                                PeerBadgeSnapshotExtractor.readParamsAlpha(paramsObj),
                                PeerBadgeSnapshotExtractor.readImageReceiverAlpha(imageReceiver));
                        if (!PeerBadgeRenderer.isAlphaVisible(alpha)) return;

                        RectF origRect = PeerBadgeSnapshotExtractor.readParamsOriginalRect(paramsObj);
                        float x, y, w, h;
                        if (origRect != null && origRect.width() > 0f && origRect.height() > 0f) {
                            x = origRect.left;
                            y = origRect.top;
                            w = origRect.width();
                            h = origRect.height();
                        } else {
                            x = PeerBadgeSnapshotExtractor.readImageReceiverX(imageReceiver);
                            y = PeerBadgeSnapshotExtractor.readImageReceiverY(imageReceiver);
                            w = PeerBadgeSnapshotExtractor.readImageReceiverW(imageReceiver);
                            h = PeerBadgeSnapshotExtractor.readImageReceiverH(imageReceiver);
                        }

                        float density = PeerBadgeRenderer.resolveDensity(parentView);
                        if (!PeerBadgeRenderer.isEligibleAvatarSize(w, h, density)) return;

                        ResolvedBadge badge = resolveAvatarBadgeForHost(dialogId, parentView, cfg);
                        if (badge == null) return;

                        drawAvatarCornerBadge(canvas, parentView, badge, x, y, w, density, alpha);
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

        Class<?> userCls = PeerBadgeSnapshotExtractor.getUserClass();
        Class<?> tlObj = userCls != null ? userCls.getSuperclass() : null;
        final Class<?> tlObjCls = (tlObj == Object.class) ? null : tlObj;

        Method setForUserOrChat = resolveImageReceiverMethod(
                irCls, "setForUserOrChat", m -> isSetForUserOrChatSignature(m, tlObjCls));
        if (setForUserOrChat == null) {
            setForUserOrChat = findSetForUserOrChatMethod(irCls, tlObjCls);
        }
        Method masterSetImage = resolveImageReceiverMethod(
                irCls, "setImage", PeerBadges::isMasterSetImageSignature);
        if (masterSetImage == null) {
            masterSetImage = findMasterSetImageMethod(irCls);
        }
        Method drawCanvas = resolveImageReceiverMethod(
                irCls, "draw", m -> m.getReturnType() == boolean.class
                        && m.getParameterCount() >= 2
                        && m.getParameterTypes()[0] == Canvas.class
                        && !m.getParameterTypes()[1].isPrimitive());
        if (drawCanvas == null) {
            drawCanvas = resolveImageReceiverMethod(
                    irCls, "draw", m -> m.getReturnType() == boolean.class
                            && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == Canvas.class);
        }
        if (drawCanvas == null) {
            drawCanvas = findDrawCanvasMethod(irCls);
        }
        if (setForUserOrChat == null || drawCanvas == null) return;

        HMethod.hookMethod(setForUserOrChat, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Integer prev = SET_USER_OR_CHAT_DEPTH.get();
                SET_USER_OR_CHAT_DEPTH.set((prev != null ? prev : 0) + 1);
                if (param.thisObject == null || param.args == null || param.args.length < 2) return;
                long dialogId = PeerBadgeSnapshotExtractor.extractDialogIdFromEntity(param.args[0]);
                if (dialogId != 0L) {
                    putPeerId(param.thisObject, dialogId);
                } else {
                    removePeerId(param.thisObject);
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
                    Object ir = param.thisObject;
                    if (ir == null) return;
                    Integer depth = SET_USER_OR_CHAT_DEPTH.get();
                    if (depth != null && depth > 0) return;

                    Object parentObj = (param.args != null && param.args.length > 9) ? param.args[9] : null;
                    Config cfg = PeerBadgesConfig.getCached();
                    boolean avatarEnabled = cfg.hasAnyActiveWork() && cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR);
                    if (!avatarEnabled) {
                        if (getPeerId(ir) != null) {
                            removePeerId(ir);
                        }
                        return;
                    }
                    if (parentObj == null && getPeerId(ir) == null) {
                        return;
                    }

                    PeerBadgeSnapshotExtractor.ensureImageReceiverReflection(ir);
                    View parentView = PeerBadgeSnapshotExtractor.readImageReceiverParentView(ir);
                    if (parentView != null) {
                        Class<?> msgCellCls = PeerBadgeSnapshotExtractor.getChatMessageCellClass();
                        if (msgCellCls != null && msgCellCls.isInstance(parentView)) {
                            return;
                        }
                    }

                    Object imgLoc = (param.args != null && param.args.length > 0) ? param.args[0] : null;
                    Object thumbLoc = (param.args != null && param.args.length > 2) ? param.args[2] : null;
                    Object mediaLoc = (param.args != null && param.args.length > 4) ? param.args[4] : null;
                    Object thumb = (param.args != null && param.args.length > 6) ? param.args[6] : null;

                    long parentDialogId = PeerBadgeSnapshotExtractor.extractDialogIdFromEntity(parentObj);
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
                        putPeerId(ir, parentDialogId);
                    } else if (action == BIND_REMOVE) {
                        removePeerId(ir);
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
                Config cfg = PeerBadgesConfig.getCached();
                if (!cfg.hasAnyActiveWork() || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR)) return;

                Integer storyDepth = STORY_DRAW_DEPTH.get();
                if (storyDepth != null && storyDepth > 0) return;

                Object ir = param.thisObject;
                if (ir == null) return;

                PeerBadgeSnapshotExtractor.ensureImageReceiverReflection(ir);
                View parentView = PeerBadgeSnapshotExtractor.readImageReceiverParentView(ir);
                if (parentView != null) {
                    Class<?> msgCellCls = PeerBadgeSnapshotExtractor.getChatMessageCellClass();
                    if (msgCellCls != null && msgCellCls.isInstance(parentView)) {
                        return;
                    }
                }

                Long dialogIdObj = getPeerId(ir);
                if (dialogIdObj == null) return;
                long dialogId = dialogIdObj;
                if (dialogId == 0L) return;

                Canvas canvas = (param.args != null && param.args.length >= 1 && param.args[0] instanceof Canvas)
                        ? (Canvas) param.args[0] : null;
                if (canvas == null) return;

                if (!isDrawableAvatarHost(parentView, ir)) return;

                float alpha = PeerBadgeSnapshotExtractor.readImageReceiverAlpha(ir);
                if (!PeerBadgeRenderer.isAlphaVisible(alpha)) return;

                float x = PeerBadgeSnapshotExtractor.readImageReceiverX(ir);
                float y = PeerBadgeSnapshotExtractor.readImageReceiverY(ir);
                float w = PeerBadgeSnapshotExtractor.readImageReceiverW(ir);
                float h = PeerBadgeSnapshotExtractor.readImageReceiverH(ir);

                float density = PeerBadgeRenderer.resolveDensity(parentView);
                if (!PeerBadgeRenderer.isEligibleAvatarSize(w, h, density)) return;

                ResolvedBadge badge = resolveAvatarBadgeForHost(dialogId, parentView, cfg);
                if (badge == null) return;

                drawAvatarCornerBadge(canvas, parentView, badge, x, y, w, density, alpha);
            }
        });
    }

    private static boolean isDrawableAvatarHost(View parentView, Object imageReceiver) {
        if (isExcludedAvatarHost(parentView)) return false;
        if (parentView != null && (parentView.getVisibility() != View.VISIBLE
                || !PeerBadgeRenderer.isAlphaVisible(parentView.getAlpha()))) {
            return false;
        }
        return PeerBadgeSnapshotExtractor.isImageReceiverVisible(imageReceiver);
    }

    private static ResolvedBadge resolveAvatarBadgeForHost(long dialogId, View parentView, Config cfg) {
        boolean onMain = MainThread.isMainThread();
        PeerBadgeSnapshotExtractor.ActiveGroupContext grp = onMain
                ? MAIN_GROUP_CTX
                : new PeerBadgeSnapshotExtractor.ActiveGroupContext();
        boolean inGroup = PeerBadgeSnapshotExtractor.resolveActiveGroupContext(parentView, grp);
        long groupChatId = inGroup ? grp.chatId : 0L;
        if (groupChatId > 0L && (dialogId <= 0L || !cfg.isBadgeEnabled(PeerBadgeKind.GROUP_MEMBER_ROLE))) {
            return null;
        }
        int account = (inGroup && grp.account >= 0) ? grp.account : UserConfig.getSelectedAccount();
        int gen = badgeCacheGen;
        long now = onMain ? System.currentTimeMillis() : 0L;
        if (onMain) {
            AVATAR_LOOKUP_KEY.account = account;
            AVATAR_LOOKUP_KEY.dialogId = dialogId;
            AVATAR_LOOKUP_KEY.groupChatId = groupChatId;
            CachedAvatarBadge hit = AVATAR_BADGE_CACHE.get(AVATAR_LOOKUP_KEY);
            if (hit != null && hit.configGen == gen && now < hit.expiresAtMs) {
                return hit.badge;
            }
        }
        MessagesController mc = MessagesController.getInstance(account);
        if (mc == null) return null;
        ResolvedBadge resolved;
        if (groupChatId > 0L) {
            // In group chat history, render strictly the sender's role inside this group.
            int role = PeerBadgeSnapshotExtractor.lookupGroupMemberRole(mc, groupChatId, dialogId);
            resolved = PeerBadgeResolver.resolveGroupMemberRoleBadge(cfg, role);
        } else {
            PeerSnapshot snap = PeerBadgeSnapshotExtractor.extractSnapshotByDialogId(mc, dialogId, cfg, false);
            resolved = PeerBadgeResolver.resolveAvatarBadge(cfg, snap, AvatarContext.STANDARD);
        }
        if (onMain) {
            AVATAR_BADGE_CACHE.put(new AvatarCacheKey(account, dialogId, groupChatId),
                    new CachedAvatarBadge(resolved, gen, now + AVATAR_BADGE_CACHE_TTL_MS));
        }
        return resolved;
    }

    private static void drawAvatarCornerBadge(
            Canvas canvas, View parentView, ResolvedBadge badge,
            float x, float y, float w, float density, float alpha) {
        if (parentView != null) {
            int curGen = badgeCacheGen;
            if (!MainThread.isMainThread()) {
                LIVE_AVATAR_VIEWS.put(parentView, Boolean.TRUE);
            } else {
                Integer trackedGen = RECENT_AVATAR_VIEW_GEN.get(parentView);
                if (trackedGen == null || trackedGen.intValue() != curGen) {
                    RECENT_AVATAR_VIEW_GEN.put(parentView, curGen);
                    LIVE_AVATAR_VIEWS.put(parentView, Boolean.TRUE);
                }
            }
        }
        float boundsW = (parentView != null && parentView.getWidth() > 0)
                ? parentView.getWidth() : canvas.getWidth();
        float boundsH = (parentView != null && parentView.getHeight() > 0)
                ? parentView.getHeight() : canvas.getHeight();
        boolean isParentRtl = parentView != null
                && parentView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        boolean avatarOnRight = PeerBadgeRenderer.resolveAvatarOnRight(x, w, boundsW, isParentRtl);
        PeerBadgeRenderer.drawCornerBadge(canvas, badge, x, y, w, boundsW, boundsH, density, avatarOnRight, alpha);
    }

    private static boolean isExcludedAvatarHost(View parentView) {
        if (parentView == null) return false;
        boolean onMain = MainThread.isMainThread();
        ViewParent curParent = parentView.getParent();
        int curHeaderGen = profileHeaderGen;
        if (onMain) {
            CachedHostFlag cached = MAIN_EXCLUDED_HOST_CACHE.get(parentView);
            if (cached != null && cached.profileHeaderGen == curHeaderGen) {
                ViewParent cachedParent = cached.parentRef != null ? cached.parentRef.get() : null;
                if (cachedParent == curParent) {
                    return cached.excluded;
                }
            }
        }
        boolean excluded = computeExcludedAvatarHost(parentView, curParent);
        if (onMain) {
            MAIN_EXCLUDED_HOST_CACHE.put(parentView, new CachedHostFlag(curParent, curHeaderGen, excluded));
        }
        return excluded;
    }

    private static boolean computeExcludedAvatarHost(View parentView, ViewParent vp) {
        Class<?> cls = parentView.getClass();

        // Exclude inline message/media/quote/forwarded ImageReceivers hosted by ChatMessageCell;
        // incoming group sender avatars attach to ChatActivity's RecyclerView (chatListView).
        Class<?> msgCellCls = PeerBadgeSnapshotExtractor.getChatMessageCellClass();
        if (msgCellCls != null && msgCellCls.isInstance(parentView)) {
            return true;
        }

        // Exclude ProfileActivity's header avatar (shrinks through 72..34dp during scroll;
        // ProfileActivity already renders the dedicated PeerBadgeStripView below Name/Status).
        // Group member UserCells inside ProfileActivity's list sit inside RecyclerListView, not
        // directly inside ProfileActivity's header container (2+ extra hops away).
        Class<?> profileCls = PeerBadgeSnapshotExtractor.getProfileActivityClass();
        if (profileCls != null && cls.getEnclosingClass() == profileCls) {
            return true;
        }
        if (hasProfileHeaderContainers) {
            if (vp instanceof ViewGroup && PROFILE_HEADER_CONTAINERS.containsKey(vp)) {
                return true;
            }
            ViewParent vpp = vp != null ? vp.getParent() : null;
            if (vpp instanceof ViewGroup && PROFILE_HEADER_CONTAINERS.containsKey(vpp)) {
                return true;
            }
        }

        // Exclude top Story bar (DialogStoriesCell$StoryCell) and ProfileStoriesView on both
        // unobfuscated and R8-flattened clients.
        return PeerBadgeSnapshotExtractor.isStoryBarHost(parentView);
    }

    private static Method resolveImageReceiverMethod(
            Class<?> irCls, String methodKey, Predicate<Method> signatureMatch) {
        String mapped = Obfuscate.getMethodName("ImageReceiver", methodKey);
        if (mapped == null || mapped.isEmpty()) return null;
        Method best = null;
        for (Method m : irCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || !mapped.equals(m.getName())) continue;
            if (!signatureMatch.test(m)) continue;
            if (best == null || m.getParameterCount() > best.getParameterCount()) {
                best = m;
            }
        }
        return best;
    }

    private static boolean isSetForUserOrChatSignature(Method m, Class<?> tlObjCls) {
        if (m.getReturnType() != void.class || m.getParameterCount() != 6) return false;
        Class<?>[] p = m.getParameterTypes();
        boolean p0Ok = tlObjCls != null
                ? p[0] == tlObjCls
                : (!p[0].isPrimitive() && p[0] != Object.class && p[0] != String.class);
        return p0Ok && p[1] == Drawable.class && p[2] == Object.class
                && p[3] == boolean.class && p[4] == int.class && p[5] == boolean.class;
    }

    private static boolean isMasterSetImageSignature(Method m) {
        if (m.getReturnType() != void.class || m.getParameterCount() < 11) return false;
        Class<?>[] p = m.getParameterTypes();
        return !p[0].isPrimitive() && p[1] == String.class
                && p[2] == p[0] && p[3] == String.class
                && p[4] == p[0] && p[5] == String.class
                && p[6] == Drawable.class && p[7] == long.class
                && p[8] == String.class && p[9] == Object.class && p[10] == int.class;
    }

    static Method findSetForUserOrChatMethod(Class<?> irCls, Class<?> tlObjCls) {
        if (irCls == null) return null;
        Method match = null;
        int count = 0;
        for (Method m : irCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || !isSetForUserOrChatSignature(m, tlObjCls)) continue;
            match = m;
            count++;
        }
        return count == 1 ? match : null;
    }

    static Method findMasterSetImageMethod(Class<?> irCls) {
        if (irCls == null) return null;
        Method match = null;
        int count = 0;
        for (Method m : irCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 11
                    || !isMasterSetImageSignature(m)) {
                continue;
            }
            match = m;
            count++;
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
        if (adCls == null && !avatarDrawableClassChecked) {
            adCls = ClassLoad.getClass(ClassNames.AVATAR_DRAWABLE, Utils.classLoader, false);
            if (adCls != null) {
                cachedAvatarDrawableClass = adCls;
                avatarDrawableClassChecked = true;
            } else if (Utils.classLoader != null) {
                avatarDrawableClassChecked = true;
            }
        }
        if (adCls != null) {
            return adCls.isInstance(obj);
        }
        return obj.getClass().getName().endsWith("AvatarDrawable");
    }

    // -------------------------------------------------------------------------
    // 3. User & Group/Channel Profiles (Dedicated Pill Strip below Name/Status)
    // -------------------------------------------------------------------------

    private static void hookProfileActivity() {
        Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
        if (profileCls == null) return;

        // Reserve a clean dynamic native header slot below Name/Online matching the wrapped pill rows
        Method headerHeightMethod = MappedReflect.resolveMethod(
                profileCls, "ProfileActivity", "getHeaderOnlyExtraHeight");
        if (headerHeightMethod != null && headerHeightMethod.getReturnType() == int.class) {
            HMethod.hookMethod(headerHeightMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (param.thisObject == null || !(param.getResult() instanceof Integer)) return;
                    Config cfg = PeerBadgesConfig.getCached();
                    if (!cfg.hasAnyActiveWork() || !cfg.isSurfaceEnabled(PeerBadgesConfig.SURFACE_PROFILE)) {
                        return;
                    }
                    ProfileStripHost host = getOrCreateProfileHost(param.thisObject);
                    int gen = badgeCacheGen;
                    int extraPx;
                    if (host.cachedHeaderExtraPx >= 0 && host.cachedHeaderGen == gen) {
                        extraPx = host.cachedHeaderExtraPx;
                    } else {
                        List<ResolvedBadge> pills = resolveProfilePillsForProfile(param.thisObject, cfg);
                        if (pills.isEmpty()) {
                            host.cachedHeaderExtraPx = 0;
                            host.cachedHeaderGen = gen;
                            return;
                        }
                        float density = resolveProfileDensity(param.thisObject);
                        float availW = resolveProfileWidthPx(param.thisObject, density);
                        int rows = PeerBadgeRenderer.measureProfileStripRowCount(pills, availW, density);
                        extraPx = Math.round(PeerBadgeRenderer.computeProfileStripExtraHeightDp(rows) * density);
                        host.cachedHeaderExtraPx = extraPx;
                        host.cachedHeaderGen = gen;
                    }
                    if (extraPx <= 0) return;
                    int orig = (Integer) param.getResult();
                    param.setResult(orig + extraPx);
                }
            });
        }

        HMethod.hookMethod(profileCls,
                Obfuscate.getMethodName("ProfileActivity", "updateProfileData"),
                boolean.class,
                new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.thisObject != null) {
                            getOrCreateProfileHost(param.thisObject).dataUpdated = true;
                        }
                        applyToProfile(param.thisObject);
                    }
                }
        );

        String updateOnline = Obfuscate.getMethodName("ProfileActivity", "updateOnlineTextView");
        hookProfileOnlineMethod(profileCls, updateOnline);
    }

    private static boolean isProfileReadyForBadgeApply(Object profileObj) {
        if (profileObj == null) return false;
        synchronized (LIVE_PROFILES) {
            ProfileStripHost host = LIVE_PROFILES.get(profileObj);
            return host != null && host.dataUpdated;
        }
    }

    private static boolean hookProfileOnlineMethod(Class<?> profileCls, String methodName) {
        if (profileCls == null || methodName == null) return false;
        if (ReflectHelper.findMethodExactIfExists(profileCls, methodName) != null) {
            HMethod.hookMethod(profileCls, methodName, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isProfileReadyForBadgeApply(param.thisObject)) return;
                    applyToProfile(param.thisObject);
                }
            });
            return true;
        }
        if (ReflectHelper.findMethodExactIfExists(profileCls, methodName, boolean.class) != null) {
            HMethod.hookMethod(profileCls, methodName, boolean.class, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isProfileReadyForBadgeApply(param.thisObject)) return;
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
            int acc = pa.getCurrentAccount();
            long userId = pa.getUserId();
            long chatId = pa.getChatId();
            PeerSnapshot snap = null;
            if (userId > 0L) {
                snap = PeerBadgeSnapshotExtractor.extractSnapshotByDialogId(acc, userId, cfg, true);
            } else if (chatId > 0L) {
                snap = PeerBadgeSnapshotExtractor.extractSnapshotByDialogId(acc, -chatId, cfg, true);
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
        Context ctx = HostApplicationContext.getApplicationContext();
        if (ctx != null && ctx.getResources() != null) {
            int dw = ctx.getResources().getDisplayMetrics().widthPixels;
            if (dw > 0) return dw;
        }
        return 360f * density;
    }

    private static float resolveProfileDensity(Object profileObj) {
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            View v = firstNonNullView(pa.getNameTextView());
            if (v == null) v = firstNonNullView(pa.getOnlineTextView());
            if (v != null) return PeerBadgeRenderer.resolveDensity(v);
        } catch (Throwable ignored) {}
        return PeerBadgeRenderer.resolveDensity(null);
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
            if (PROFILE_HEADER_CONTAINERS.put(contentView, Boolean.TRUE) == null) {
                profileHeaderGen++;
            }
            hasProfileHeaderContainers = true;

            Config cfg = PeerBadgesConfig.getCached();
            List<ResolvedBadge> pills = resolveProfilePillsForProfile(profileObj, cfg);
            float density = PeerBadgeRenderer.resolveDensity(contentView);
            float availW = contentView.getWidth() > 0
                    ? contentView.getWidth()
                    : resolveProfileWidthPx(profileObj, density);
            int rows = PeerBadgeRenderer.measureProfileStripRowCount(pills, availW, density);
            int extraPx = Math.round(PeerBadgeRenderer.computeProfileStripExtraHeightDp(rows) * density);
            int stripHeightPx = Math.round(PeerBadgeRenderer.computeProfileStripHeightDp(rows) * density);
            boolean extraChanged = (host.lastAppliedExtraPx != extraPx);
            host.lastAppliedExtraPx = extraPx;
            host.cachedHeaderExtraPx = extraPx;
            host.cachedHeaderGen = badgeCacheGen;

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
                final WeakReference<Object> profileRef = new WeakReference<>(profileObj);
                strip = new PeerBadgeStripView(contentView.getContext(), density,
                        () -> MainThread.post(() -> {
                            Object target = profileRef.get();
                            if (target != null) {
                                applyToProfile(target);
                            }
                        }));
                strip.setAnchorViews(contentView, nameView, onlineView);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, stripHeightPx);
                int insertIdx = PeerBadgeRenderer.computeStripInsertIndex(contentView, nameView, onlineView);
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

    // -------------------------------------------------------------------------
    // Hook decision helpers & backward-compatible test-visible facades
    // -------------------------------------------------------------------------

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

    static long resolveOriginalDialogId(long argDialogId, Long beforeHookId, Long disableStoriesOrigId) {
        if (argDialogId != 0L) return argDialogId;
        if (beforeHookId != null && beforeHookId != 0L) return beforeHookId;
        if (disableStoriesOrigId != null && disableStoriesOrigId != 0L) return disableStoriesOrigId;
        return 0L;
    }
}
