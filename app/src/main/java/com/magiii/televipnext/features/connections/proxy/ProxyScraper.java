package com.magiii.televipnext.features.connections.proxy;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.utils.HostApplicationContext;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.settings.sheets.ProxyScraperSheet;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
/**
 * Adds two one-tap rows directly below "Use Proxy" in Telegram's Proxy Settings
 * ({@code ProxyListActivity}):
 * <ol>
 *   <li><b>Scrape Proxies</b>: fetches fresh MTProto proxies directly via Telegram's native
 *       MTProto API ({@code contacts.resolveUsername} + {@code messages.getHistory}) from the
 *       public channel(s) configured in {@link ProxyScraperConfig} (supports round-robin or
 *       sequential selection, configurable max count, persisted peer cache, per-channel
 *       timeouts, and auto-pruning of dead/non-proxy channels; long-press opens
 *       {@link ProxyScraperSheet}).</li>
 *   <li><b>Remove Dead Proxies</b>: shows a live count of checked-unavailable proxies and removes
 *       only dead entries in one tap while keeping all working proxies and {@code currentProxy}.</li>
 * </ol>
 */
public final class ProxyScraper {

    public static final String DEFAULT_CHANNEL_USERNAME = ProxyScraperConfig.DEFAULT_CHANNEL_USERNAME;
    public static final int HISTORY_LIMIT = 20;
    public static final int MAX_HISTORY_LIMIT = 35;
    public static final int MAX_IMPORT_PER_SCRAPE = ProxyScraperConfig.DEFAULT_MAX_COUNT;
    public static final int MAX_SOURCE_CHANNELS = ProxyScraperConfig.MAX_SOURCE_CHANNELS;

    private static final int INJECTED_ROW_COUNT = 2;
    private static final int CHUNK_SIZE = 5;
    private static final int MAX_CONCURRENT_CHANNELS = 3;
    private static final long SCRAPE_STABLE_ID = 0x54565052L;
    private static final long CLEAN_DEAD_STABLE_ID = 0x54565053L;
    private static final int TAG_INJECTED_ROW = 0x54565052;
    private static final int TAG_ORIG_TEXT_COLOR = 0x54565054;
    private static final long DEAD_REFRESH_DEBOUNCE_MS = 150L;
    private static final String ROW_KIND_SCRAPE = "scrape";
    private static final String ROW_KIND_CLEAN_DEAD = "clean_dead";
    private static final long REQUEST_TIMEOUT_MS = 12_000L;
    private static final long PER_CHANNEL_TIMEOUT_MS = 8_000L;
    private static final long MAX_SESSION_TIMEOUT_MS = 35_000L;

    private static final Map<Object, ActivityState> ACTIVITY_STATES =
            Collections.synchronizedMap(new WeakHashMap<>());
    // WeakReference values prevent WeakHashMap strong-value cycles between adapter and activity
    private static final Map<Object, WeakReference<Object>> ADAPTER_TO_ACTIVITY =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<Class<?>> HOOKED_ADAPTER_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<String, ResolvedChannel> CHANNEL_CACHE =
            new ConcurrentHashMap<>();
    private static final ThreadLocal<Integer> UPDATE_ROWS_DEPTH =
            ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<Boolean> UPDATE_ROWS_ORIG_NOTIFY = new ThreadLocal<>();

    private static volatile boolean initialized = false;
    private static volatile Method cachedUpdateRowsMethod;
    private static volatile List<Field> cachedRowFields;
    private static volatile Field cachedUseProxyRowField;
    private static volatile Field cachedProxyAddRowField;

    private ProxyScraper() {}

    public static final class ScrapedProxy {
        public final String server;
        public final int port;
        public final String secret;
        public final String canonicalUrl;

        public ScrapedProxy(String server, int port, String secret) {
            this.server = server;
            this.port = port;
            this.secret = secret;
            this.canonicalUrl = "https://t.me/proxy?server=" + ProxyScraperParser.percentEncode(server)
                    + "&port=" + port + "&secret=" + ProxyScraperParser.percentEncode(secret);
        }

        public String dedupKey() {
            return buildDedupKey(server, port, secret);
        }

        static String buildDedupKey(String server, int port, String secret) {
            return server.toLowerCase(Locale.US) + ":" + port + ":" + secret;
        }
    }

    public enum VerifyStatus {
        OK,
        NOT_FOUND,
        NO_PROXIES,
        NETWORK_ERROR
    }

    public static final class ChannelVerifyResult {
        public final String username;
        public final VerifyStatus status;
        public final int proxyCount;

        public ChannelVerifyResult(String username, VerifyStatus status, int proxyCount) {
            this.username = username;
            this.status = status;
            this.proxyCount = proxyCount;
        }
    }

    public interface VerifyHandle {
        void cancel();
    }

    public interface ChannelVerifyCallback {
        void onResult(ChannelVerifyResult result);
    }

    static final class ResolvedChannel {
        final long channelId;
        final long accessHash;
        final String canonicalUsername;

        ResolvedChannel(long channelId, long accessHash, String canonicalUsername) {
            this.channelId = channelId;
            this.accessHash = accessHash;
            this.canonicalUsername = canonicalUsername;
        }
    }

    private static final class ActivityState {
        volatile int useProxyRow = 0;
        volatile int scrapeRow = -1;
        volatile int cleanDeadRow = -1;
        volatile boolean scraping = false;
        volatile boolean cleaning = false;
        volatile String scrapingLabel = null;
        volatile int lastDeadCount = -1;
        volatile Integer primaryTextColor = null;
        volatile WeakReference<Object> listAdapterRef;
        volatile WeakReference<Object> listViewRef;
        Runnable deadRefreshRunnable;

        Object getListAdapter() {
            WeakReference<Object> r = listAdapterRef;
            return r != null ? r.get() : null;
        }

        void setListAdapter(Object adapter) {
            listAdapterRef = adapter != null ? new WeakReference<>(adapter) : null;
        }

        Object getListView() {
            WeakReference<Object> r = listViewRef;
            return r != null ? r.get() : null;
        }

        void setListView(Object view) {
            listViewRef = view != null ? new WeakReference<>(view) : null;
        }
    }

    private static final class ScrapeSession {
        final int account;
        final long userId;
        final Object connMgr;
        final WeakReference<Object> activityRef;
        final ActivityState state;
        final List<String> channels;
        final int maxCount;
        final int fetchMode;
        final int maxConcurrency;
        final int perChannelLimit;
        final Set<String> existingProxyKeys;
        final List<List<ScrapedProxy>> perChannelResults;
        final Set<String> freshSeenKeys = new HashSet<>();
        final List<String> deadChannels = new ArrayList<>();
        final Set<Integer> activeReqIds = new HashSet<>();
        final Object lock = new Object();
        final AtomicBoolean completed = new AtomicBoolean(false);
        final AtomicInteger succeededChannels = new AtomicInteger(0);
        final Runnable timeoutTask;
        int nextChannelIndex = 0;
        int inFlightCount = 0;
        int settledCount = 0;
        int totalExtractedCount = 0;

        ScrapeSession(
                int account,
                long userId,
                Object connMgr,
                Object activity,
                ActivityState state,
                List<String> channels,
                Set<String> existingProxyKeys,
                int maxCount,
                int fetchMode) {
            this.account = account;
            this.userId = userId;
            this.connMgr = connMgr;
            this.activityRef = new WeakReference<>(activity);
            this.state = state;
            this.channels = channels;
            this.existingProxyKeys = existingProxyKeys != null ? existingProxyKeys : Collections.emptySet();
            this.maxCount = ProxyScraperConfig.sanitizeMaxCount(maxCount);
            this.fetchMode = ProxyScraperConfig.sanitizeFetchMode(fetchMode);
            this.maxConcurrency = (this.fetchMode == ProxyScraperConfig.MODE_SEQUENTIAL || channels.size() <= 1)
                    ? 1
                    : Math.min(MAX_CONCURRENT_CHANNELS, channels.size());
            if (channels.size() <= 1 || this.fetchMode == ProxyScraperConfig.MODE_SEQUENTIAL) {
                this.perChannelLimit = Math.min(MAX_HISTORY_LIMIT, Math.max(HISTORY_LIMIT, this.maxCount));
            } else {
                int share = (this.maxCount + channels.size() - 1) / channels.size() + 6;
                this.perChannelLimit = Math.max(10, Math.min(30, share));
            }
            this.perChannelResults = new ArrayList<>(channels.size());
            for (int i = 0; i < channels.size(); i++) {
                this.perChannelResults.add(Collections.emptyList());
            }
            this.timeoutTask = () -> {
                if (!completed.compareAndSet(false, true)) return;
                cancelAllActiveRequests();
                finishOnMain();
            };
        }

        void trackRequest(int reqId) {
            if (reqId <= 0) return;
            boolean shouldCancel;
            synchronized (lock) {
                shouldCancel = completed.get();
                if (!shouldCancel) {
                    activeReqIds.add(reqId);
                }
            }
            if (shouldCancel) {
                ProxyScraperMtproto.cancelMtprotoRequest(connMgr, reqId);
            }
        }

        void untrackRequest(int reqId) {
            if (reqId <= 0) return;
            synchronized (lock) {
                activeReqIds.remove(reqId);
            }
        }

        private void cancelAllActiveRequests() {
            List<Integer> ids;
            synchronized (lock) {
                ids = new ArrayList<>(activeReqIds);
                activeReqIds.clear();
            }
            for (int id : ids) {
                ProxyScraperMtproto.cancelMtprotoRequest(connMgr, id);
            }
        }

        void updateProgress() {
            int done;
            synchronized (lock) {
                done = settledCount;
            }
            if (channels.size() > 1) {
                int shown = Math.min(channels.size(), done + 1);
                state.scrapingLabel = Translator.get(Keys.ProxyScraperFetching)
                        + " (" + shown + "/" + channels.size() + ")";
            } else {
                state.scrapingLabel = Translator.get(Keys.ProxyScraperFetching);
            }
            MainThread.post(() -> refreshRowUi(state, state.scrapeRow));
        }

        void dispatchMore() {
            List<Integer> toStart = new ArrayList<>();
            boolean shouldFinish = false;
            synchronized (lock) {
                if (completed.get()) return;
                while (inFlightCount < maxConcurrency && nextChannelIndex < channels.size()) {
                    if (fetchMode == ProxyScraperConfig.MODE_SEQUENTIAL && freshSeenKeys.size() >= maxCount) {
                        break;
                    }
                    toStart.add(nextChannelIndex++);
                    inFlightCount++;
                }
                if (inFlightCount == 0) {
                    shouldFinish = true;
                }
            }
            if (shouldFinish) {
                finish();
                return;
            }
            updateProgress();
            for (int idx : toStart) {
                startChannelScrapeTask(this, idx);
            }
        }

        void onChannelSettled(int index, List<ScrapedProxy> scraped, boolean succeeded, boolean markDead) {
            if (completed.get()) return;
            synchronized (lock) {
                if (succeeded) {
                    succeededChannels.incrementAndGet();
                }
                if (markDead && index >= 0 && index < channels.size()) {
                    deadChannels.add(channels.get(index));
                }
                if (scraped != null && !scraped.isEmpty()) {
                    perChannelResults.set(index, scraped);
                    totalExtractedCount += scraped.size();
                    for (ScrapedProxy sp : scraped) {
                        String key = sp.dedupKey();
                        if (!existingProxyKeys.contains(key)) {
                            freshSeenKeys.add(key);
                        }
                    }
                }
                inFlightCount = Math.max(0, inFlightCount - 1);
                settledCount++;
            }
            dispatchMore();
        }

        void finish() {
            MainThread.post(() -> {
                if (!completed.compareAndSet(false, true)) return;
                MainThread.removeCallbacks(timeoutTask);
                cancelAllActiveRequests();
                finishOnMain();
            });
        }

        private void finishOnMain() {
            final Context ctx = resolveToastContext(state);

            List<List<ScrapedProxy>> resultsSnapshot;
            List<String> deadSnapshot;
            int extractedTotal;
            synchronized (lock) {
                resultsSnapshot = new ArrayList<>(perChannelResults);
                deadSnapshot = new ArrayList<>(deadChannels);
                extractedTotal = totalExtractedCount;
            }

            int pruned = 0;
            if (!deadSnapshot.isEmpty()) {
                ProxyScraperConfig.PruneResult pruneRes = ProxyScraperConfig.pruneChannels(deadSnapshot);
                pruned = pruneRes.removedCount;
                for (String dead : deadSnapshot) {
                    evictCachedChannel(userId, dead);
                }
            }
            final String prunedSuffix = pruned > 0
                    ? " \u00B7 " + Translator.get(Keys.ProxyScraperChannelsPruned, pruned)
                    : "";

            List<ScrapedProxy> selected = ProxyScraperParser.selectProxies(resultsSnapshot, existingProxyKeys, maxCount, fetchMode);

            if (succeededChannels.get() == 0 && extractedTotal == 0) {
                state.scraping = false;
                state.scrapingLabel = null;
                refreshRowUi(state, state.scrapeRow);
                String msg = pruned > 0
                        ? Translator.get(Keys.ProxyScraperChannelsPruned, pruned)
                        : Translator.get(Keys.ProxyScraperFailed);
                if (ctx != null) AndroidHelpers.showToast(ctx, msg);
                return;
            }
            if (extractedTotal == 0) {
                state.scraping = false;
                state.scrapingLabel = null;
                refreshRowUi(state, state.scrapeRow);
                String msg = pruned > 0
                        ? Translator.get(Keys.ProxyScraperChannelsPruned, pruned)
                        : Translator.get(Keys.ProxyScraperEmpty);
                if (ctx != null) AndroidHelpers.showToast(ctx, msg);
                return;
            }
            if (selected.isEmpty()) {
                state.scraping = false;
                state.scrapingLabel = null;
                refreshRowUi(state, state.scrapeRow);
                if (ctx != null) AndroidHelpers.showToast(ctx, Translator.get(Keys.ProxyScraperUpToDate) + prunedSuffix);
                return;
            }

            ProxyScraperStore.addProxiesToSharedConfigChunked(selected, CHUNK_SIZE, added -> {
                state.scraping = false;
                state.scrapingLabel = null;
                Object act = activityRef.get();
                Object lv = state.getListView();
                if (act != null && lv instanceof View && ((View) lv).isAttachedToWindow()) {
                    refreshProxyListActivity(act, state);
                } else {
                    refreshRowUi(state, state.scrapeRow);
                }

                String baseToast = added > 0
                        ? Translator.get(Keys.ProxyScraperAdded, added)
                        : Translator.get(Keys.ProxyScraperUpToDate);
                if (ctx != null) AndroidHelpers.showToast(ctx, baseToast + prunedSuffix);
            });
        }
    }

    private static final class ChannelTask {
        final ScrapeSession session;
        final int index;
        final String username;
        final AtomicBoolean done = new AtomicBoolean(false);
        final AtomicInteger currentReqId = new AtomicInteger(0);
        final Runnable timeoutRunnable;

        ChannelTask(ScrapeSession session, int index, String username) {
            this.session = session;
            this.index = index;
            this.username = username;
            this.timeoutRunnable = () -> {
                if (!done.compareAndSet(false, true)) return;
                int id = currentReqId.getAndSet(0);
                session.untrackRequest(id);
                ProxyScraperMtproto.cancelMtprotoRequest(session.connMgr, id);
                // Per-channel timeout is transient — never mark channel dead
                session.onChannelSettled(index, null, false, false);
            };
        }

        void setActiveRequest(int reqId) {
            if (reqId <= 0) return;
            if (done.get()) {
                ProxyScraperMtproto.cancelMtprotoRequest(session.connMgr, reqId);
                return;
            }
            int prev = currentReqId.getAndSet(reqId);
            if (prev > 0 && prev != reqId) {
                session.untrackRequest(prev);
            }
            session.trackRequest(reqId);
            if (done.get() && currentReqId.compareAndSet(reqId, 0)) {
                session.untrackRequest(reqId);
                ProxyScraperMtproto.cancelMtprotoRequest(session.connMgr, reqId);
            }
        }

        void settle(List<ScrapedProxy> scraped, boolean succeeded, boolean markDead) {
            if (!done.compareAndSet(false, true)) return;
            MainThread.removeCallbacks(timeoutRunnable);
            int id = currentReqId.getAndSet(0);
            session.untrackRequest(id);
            session.onChannelSettled(index, scraped, succeeded, markDead);
        }
    }

    public static boolean isEnabled() {
        return ProxyScraperConfig.isEnabled();
    }

    public static List<String> getConfiguredChannels() {
        return ProxyScraperConfig.getChannels();
    }

    public static void clearChannelCache() {
        CHANNEL_CACHE.clear();
        ProxyScraperConfig.clearCachedPeers();
    }

    private static ResolvedChannel lookupCachedChannel(long userId, String username) {
        String key = ProxyScraperConfig.buildPeerCacheKey(userId, username);
        if (key == null) return null;
        ResolvedChannel mem = CHANNEL_CACHE.get(key);
        if (mem != null) return mem;
        ProxyScraperConfig.CachedPeer persisted = ProxyScraperConfig.getCachedPeer(userId, username);
        if (persisted != null && persisted.channelId != 0L) {
            ResolvedChannel rc = new ResolvedChannel(
                    persisted.channelId, persisted.accessHash, persisted.canonicalUsername);
            CHANNEL_CACHE.put(key, rc);
            return rc;
        }
        return null;
    }

    private static void saveCachedChannel(long userId, String username, ResolvedChannel channel) {
        if (channel == null || channel.channelId == 0L) return;
        String key = ProxyScraperConfig.buildPeerCacheKey(userId, username);
        if (key != null) {
            CHANNEL_CACHE.put(key, channel);
        }
        ProxyScraperConfig.putCachedPeer(userId, username, channel.channelId, channel.accessHash, channel.canonicalUsername);
    }

    private static void evictCachedChannel(long userId, String username) {
        String key = ProxyScraperConfig.buildPeerCacheKey(userId, username);
        if (key != null) {
            CHANNEL_CACHE.remove(key);
        }
        ProxyScraperConfig.removeCachedPeer(userId, username);
    }

    public static void refreshActiveInstances() {
        List<ActivityState> snapshot;
        synchronized (ACTIVITY_STATES) {
            snapshot = new ArrayList<>(ACTIVITY_STATES.values());
        }
        for (ActivityState state : snapshot) {
            if (state == null || state.scrapeRow < 0) continue;
            Object lv = state.getListView();
            if (lv instanceof View && ((View) lv).isAttachedToWindow()) {
                refreshRowUi(state, state.scrapeRow);
            }
        }
    }

    public static void init() {
        if (initialized) return;
        synchronized (ProxyScraper.class) {
            if (initialized) return;
            try {
                Class<?> proxyListCls = ClassLoad.getClass(ClassNames.PROXY_LIST_ACTIVITY, Utils.classLoader, false);
                if (proxyListCls == null) {
                    Logger.w("ProxyScraper: ProxyListActivity class not found");
                    return;
                }

                Method updateRowsMethod = ProxyScraperReflect.resolveUpdateRowsMethod(proxyListCls);
                if (updateRowsMethod == null) {
                    Logger.w("ProxyScraper: ProxyListActivity.updateRows not found");
                    return;
                }
                cachedUpdateRowsMethod = updateRowsMethod;
                cachedRowFields = ProxyScraperReflect.resolveRowFields(proxyListCls);
                cachedUseProxyRowField = ProxyScraperReflect.resolveNamedIntField(proxyListCls, "useProxyRow");
                cachedProxyAddRowField = ProxyScraperReflect.resolveNamedIntField(proxyListCls, "proxyAddRow");

                if (cachedRowFields.isEmpty()) {
                    Logger.w("ProxyScraper: no row index fields resolved on ProxyListActivity");
                    return;
                }

                hookUpdateRows(updateRowsMethod);
                hookCreateView(proxyListCls);
                hookDidReceivedNotification(proxyListCls);
                initialized = true;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Hooks on ProxyListActivity & its ListAdapter
    // -------------------------------------------------------------------------

    /**
     * Checks whether the outermost {@code ProxyListActivity.updateRows(boolean, ...)} call
     * requested an update+notify without mutating {@code args[0]}.
     *
     * <p>Telegram's {@code ProxyListActivity.updateRows(boolean update)} gates reloading its local
     * {@code proxyList} from {@code SharedConfig.proxyList}, sorting, and starting ping checks on
     * {@code args[0] == true} — not only {@code listAdapter.notifyDataSetChanged()}. Rewriting
     * {@code args[0]} to {@code false} leaves the activity's local {@code proxyList} permanently
     * empty until the hook is disabled.
     */
    static boolean shouldRenotifyAfterUpdateRows(Object[] args) {
        return args != null && args.length > 0 && Boolean.TRUE.equals(args[0]);
    }

    static void shiftRowsAfterUseProxy(
            Object activity, List<Field> rowFields, Field useProxyRowField, int useRow) {
        if (activity == null || rowFields == null || useRow < 0) return;
        for (Field f : rowFields) {
            if (f.equals(useProxyRowField)) continue;
            try {
                int val = f.getInt(activity);
                if (val > useRow) {
                    f.setInt(activity, val + INJECTED_ROW_COUNT);
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void hookUpdateRows(Method updateRowsMethod) {
        HMethod.hookMethod(updateRowsMethod, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Integer d = UPDATE_ROWS_DEPTH.get();
                int depth = d != null ? d : 0;
                if (depth == 0) {
                    UPDATE_ROWS_ORIG_NOTIFY.set(shouldRenotifyAfterUpdateRows(param.args));
                }
                UPDATE_ROWS_DEPTH.set(depth + 1);
            }

            @Override
            protected void afterMethod(MethodHookParam param) {
                Integer d = UPDATE_ROWS_DEPTH.get();
                int next = Math.max(0, (d != null ? d : 1) - 1);
                UPDATE_ROWS_DEPTH.set(next);
                if (next > 0) return;

                boolean origNotify = Boolean.TRUE.equals(UPDATE_ROWS_ORIG_NOTIFY.get());
                UPDATE_ROWS_ORIG_NOTIFY.remove();
                if (param.hasThrowable()) return;

                Object activity = param.thisObject;
                if (activity == null) return;
                ActivityState state = getOrCreateState(activity);
                if (!isEnabled()) {
                    state.scrapeRow = -1;
                    state.cleanDeadRow = -1;
                    return;
                }

                int useRow = readUseProxyRow(activity);
                if (useRow < 0) {
                    state.scrapeRow = -1;
                    state.cleanDeadRow = -1;
                    return;
                }

                // Shift every row/count field after useProxyRow down by +2 for scrapeRow & cleanDeadRow
                shiftRowsAfterUseProxy(activity, cachedRowFields, cachedUseProxyRowField, useRow);

                state.useProxyRow = useRow;
                state.scrapeRow = useRow + 1;
                state.cleanDeadRow = useRow + 2;
                state.lastDeadCount = ProxyScraperStore.countDeadProxies();

                if (origNotify) {
                    Object adapter = state.getListAdapter();
                    if (adapter == null) adapter = ProxyScraperReflect.findListAdapter(activity);
                    if (adapter != null) {
                        state.setListAdapter(adapter);
                        ProxyScraperReflect.invokeNotifyDataSetChanged(adapter);
                    }
                }
            }
        });
    }

    private static void hookCreateView(Class<?> proxyListCls) {
        Method createView = ProxyScraperReflect.resolveCreateViewMethod(proxyListCls);
        if (createView == null) {
            Logger.w("ProxyScraper: ProxyListActivity.createView not found");
            return;
        }
        HMethod.hookMethod(createView, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                Object activity = param.thisObject;
                if (activity == null) return;
                try {
                    ActivityState state = getOrCreateState(activity);
                    Object listView = ProxyScraperReflect.findListView(activity);
                    Object listAdapter = ProxyScraperReflect.findListAdapter(activity);
                    state.setListView(listView);
                    state.setListAdapter(listAdapter);

                    if (listAdapter != null) {
                        ADAPTER_TO_ACTIVITY.put(listAdapter, new WeakReference<>(activity));
                        ensureAdapterClassHooked(listAdapter.getClass());
                    }
                    if (listView != null) {
                        wrapItemClickListener(listView, activity, state);
                        wrapItemLongClickListener(listView, activity, state);
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        });
    }

    private static void hookDidReceivedNotification(Class<?> proxyListCls) {
        Method didRecv = resolveDidReceivedNotificationMethod(proxyListCls);
        if (didRecv == null) return;
        HMethod.hookMethod(didRecv, new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                Object activity = param.thisObject;
                if (activity == null || !isEnabled()) return;
                ActivityState state = ACTIVITY_STATES.get(activity);
                if (state == null || state.cleanDeadRow < 0) return;

                scheduleDeadCountRefresh(state);
            }
        });
    }

    private static Method resolveDidReceivedNotificationMethod(Class<?> proxyListCls) {
        String mapped = Obfuscate.getMethodName(
                "NotificationCenter$NotificationCenterDelegate", "didReceivedNotification");
        if (mapped != null && !mapped.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(
                    proxyListCls, mapped, int.class, int.class, Object[].class);
            if (m != null) return m;
        }
        if (!"didReceivedNotification".equals(mapped)) {
            Method raw = ReflectHelper.findMethodExactIfExists(
                    proxyListCls, "didReceivedNotification", int.class, int.class, Object[].class);
            if (raw != null) return raw;
        }
        Method unique = null;
        for (Method m : proxyListCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 3 && p[0] == int.class && p[1] == int.class && p[2] == Object[].class) {
                    if (unique != null) return null;
                    unique = m;
                }
            }
        }
        return unique;
    }

    private static void scheduleDeadCountRefresh(ActivityState state) {
        if (state.deadRefreshRunnable == null) {
            final WeakReference<ActivityState> stateRef = new WeakReference<>(state);
            state.deadRefreshRunnable = () -> {
                ActivityState st = stateRef.get();
                if (st == null || !isEnabled() || st.cleanDeadRow < 0) return;
                int dead = ProxyScraperStore.countDeadProxies();
                if (dead != st.lastDeadCount) {
                    st.lastDeadCount = dead;
                    refreshRowUi(st, st.cleanDeadRow);
                }
            };
        }
        MainThread.removeCallbacks(state.deadRefreshRunnable);
        MainThread.postDelayed(state.deadRefreshRunnable, DEAD_REFRESH_DEBOUNCE_MS);
    }

    private static Object getActivityForAdapter(Object adapter) {
        WeakReference<Object> ref = ADAPTER_TO_ACTIVITY.get(adapter);
        return ref != null ? ref.get() : null;
    }

    private static void ensureAdapterClassHooked(Class<?> adapterCls) {
        if (adapterCls == null || !HOOKED_ADAPTER_CLASSES.add(adapterCls)) return;
        ProxyScraperReflect.AdapterMethods am = ProxyScraperReflect.getOrResolveAdapterMethods(adapterCls);

        if (am.getItemViewType != null) {
            HMethod.hookMethod(am.getItemViewType, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Object activity = getActivityForAdapter(param.thisObject);
                    if (activity == null || !isEnabled()) return;
                    ActivityState state = ACTIVITY_STATES.get(activity);
                    if (state == null || state.scrapeRow < 0) return;
                    int pos = (Integer) param.args[0];
                    if (pos == state.scrapeRow || pos == state.cleanDeadRow) {
                        int addRow = ProxyScraperReflect.readProxyAddRow(activity, cachedProxyAddRowField);
                        if (addRow >= 0 && addRow != pos) {
                            param.args[0] = addRow;
                        }
                    }
                }
            });
        }

        if (am.getItemId != null) {
            HMethod.hookMethod(am.getItemId, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Object activity = getActivityForAdapter(param.thisObject);
                    if (activity == null || !isEnabled()) return;
                    ActivityState state = ACTIVITY_STATES.get(activity);
                    if (state == null || state.scrapeRow < 0) return;
                    int pos = (Integer) param.args[0];
                    if (pos == state.scrapeRow) {
                        param.setResult(SCRAPE_STABLE_ID);
                    } else if (pos == state.cleanDeadRow) {
                        param.setResult(CLEAN_DEAD_STABLE_ID);
                    }
                }
            });
        }

        if (am.isEnabled != null) {
            HMethod.hookMethod(am.isEnabled, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Object activity = getActivityForAdapter(param.thisObject);
                    if (activity == null || !isEnabled()) return;
                    View itemView = ProxyScraperReflect.extractViewHolderItemView(param.args[0]);
                    if (itemView != null && itemView.getTag(TAG_INJECTED_ROW) != null) {
                        param.setResult(Boolean.TRUE);
                    }
                }
            });
        }

        if (am.onBindViewHolder != null) {
            HMethod.hookMethod(am.onBindViewHolder, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Object activity = getActivityForAdapter(param.thisObject);
                    if (activity == null) return;
                    ActivityState state = ACTIVITY_STATES.get(activity);
                    View itemView = ProxyScraperReflect.extractViewHolderItemView(param.args[0]);
                    if (state == null || !isEnabled() || state.scrapeRow < 0) {
                        restoreInjectedCellState(itemView);
                        return;
                    }
                    int pos = (Integer) param.args[1];
                    if (pos == state.scrapeRow) {
                        if (itemView != null) {
                            itemView.setTag(TAG_INJECTED_ROW, ROW_KIND_SCRAPE);
                            bindScrapeRowView(itemView, state);
                        }
                        param.setResult(null);
                    } else if (pos == state.cleanDeadRow) {
                        if (itemView != null) {
                            itemView.setTag(TAG_INJECTED_ROW, ROW_KIND_CLEAN_DEAD);
                            bindCleanDeadRowView(itemView, param.thisObject, state);
                        }
                        param.setResult(null);
                    } else {
                        restoreInjectedCellState(itemView);
                    }
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    Object activity = getActivityForAdapter(param.thisObject);
                    if (activity == null || !isEnabled()) return;
                    ActivityState state = ACTIVITY_STATES.get(activity);
                    if (state == null || state.scrapeRow < 0) return;
                    int pos = (Integer) param.args[1];
                    if (pos != state.useProxyRow) return;

                    View itemView = ProxyScraperReflect.extractViewHolderItemView(param.args[0]);
                    if (itemView == null) return;

                    TextView tv = ProxyScraperReflect.findFirstTextView(itemView);
                    if (tv != null) {
                        state.primaryTextColor = tv.getCurrentTextColor();
                    }
                    if (itemView.willNotDraw()) {
                        ensureUseProxyDivider(itemView, tv);
                    }
                }
            });
        }
    }

    private static void bindScrapeRowView(View cell, ActivityState state) {
        String title = Translator.get(Keys.ProxyScraperRowTitle);
        String value = state.scraping
                ? (state.scrapingLabel != null
                        ? state.scrapingLabel
                        : Translator.get(Keys.ProxyScraperFetching))
                : ProxyScraperConfig.formatChannelsBadge(ProxyScraperConfig.getChannels());
        bindTextSettingsCell(cell, state, title, value, true);
    }

    private static void bindCleanDeadRowView(View cell, Object adapter, ActivityState state) {
        int deadCount = ProxyScraperStore.countDeadProxies();
        state.lastDeadCount = deadCount;
        String title = Translator.get(Keys.ProxyScraperRemoveDeadTitle);
        String value = deadCount > 0 ? String.valueOf(deadCount) : "";
        boolean showDivider = adapter != null && shouldShowDividerAfter(adapter, state, state.cleanDeadRow);
        bindTextSettingsCell(cell, state, title, value, showDivider);
    }

    private static boolean shouldShowDividerAfter(Object adapter, ActivityState state, int rowPos) {
        try {
            ProxyScraperReflect.AdapterMethods am = ProxyScraperReflect.getCachedAdapterMethods(adapter.getClass());
            if (am == null || am.getItemViewType == null) return false;
            int nextRow = rowPos + 1;
            Object useType = am.getItemViewType.invoke(adapter, state.useProxyRow);
            Object nextType = am.getItemViewType.invoke(adapter, nextRow);
            return useType != null && useType.equals(nextType);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void bindTextSettingsCell(
            View cell, ActivityState state, String title, String value, boolean divider) {
        try {
            if (cell.getTag(TAG_ORIG_TEXT_COLOR) == null) {
                TextView origTv = ProxyScraperReflect.findFirstTextView(cell);
                if (origTv != null) {
                    cell.setTag(TAG_ORIG_TEXT_COLOR, origTv.getCurrentTextColor());
                }
            }
            int primaryColor = state.primaryTextColor != null
                    ? state.primaryTextColor
                    : (Theme.isLight() ? 0xFF222222 : 0xFFFFFFFF);
            applyCellTextColor(cell, primaryColor);

            Method set4 = ProxyScraperReflect.findMethodByParamTypes(cell.getClass(),
                    CharSequence.class, CharSequence.class, boolean.class, boolean.class);
            if (set4 != null) {
                set4.invoke(cell, title, value, false, divider);
                return;
            }
            Method set3CharSeq = ProxyScraperReflect.findMethodByParamTypes(cell.getClass(),
                    CharSequence.class, CharSequence.class, boolean.class);
            if (set3CharSeq != null) {
                set3CharSeq.invoke(cell, title, value, divider);
                return;
            }
            Method set3Str = ProxyScraperReflect.findMethodByParamTypes(cell.getClass(),
                    String.class, String.class, boolean.class);
            if (set3Str != null) {
                set3Str.invoke(cell, title, value, divider);
                return;
            }
            Method set2 = ProxyScraperReflect.findMethodByParamTypes(cell.getClass(), CharSequence.class, boolean.class);
            if (set2 != null) {
                String combined = (value != null && !value.isEmpty()) ? (title + " (" + value + ")") : title;
                set2.invoke(cell, combined, divider);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void restoreInjectedCellState(View itemView) {
        if (itemView == null) return;
        itemView.setTag(TAG_INJECTED_ROW, null);
        Object origColor = itemView.getTag(TAG_ORIG_TEXT_COLOR);
        if (origColor instanceof Integer) {
            itemView.setTag(TAG_ORIG_TEXT_COLOR, null);
            applyCellTextColor(itemView, (Integer) origColor);
        }
    }

    private static void applyCellTextColor(View cell, int color) {
        try {
            Method setTextColor = ReflectHelper.findMethodExactIfExists(cell.getClass(), "setTextColor", int.class);
            if (setTextColor != null) {
                setTextColor.invoke(cell, color);
            } else {
                TextView tv = ProxyScraperReflect.findFirstTextView(cell);
                if (tv != null) tv.setTextColor(color);
            }
        } catch (Throwable ignored) {}
    }

    private static void ensureUseProxyDivider(View checkCell, TextView titleTv) {
        try {
            CharSequence title = titleTv != null ? titleTv.getText() : null;
            if (title == null) return;

            Boolean checked = readCheckCellState(checkCell);
            if (checked == null) return;

            Method setTextAndCheck = ProxyScraperReflect.findMethodByParamTypes(
                    checkCell.getClass(), CharSequence.class, boolean.class, boolean.class);
            if (setTextAndCheck != null) {
                setTextAndCheck.invoke(checkCell, title, checked.booleanValue(), true);
            }
        } catch (Throwable ignored) {}
    }

    private static Boolean readCheckCellState(View checkCell) {
        try {
            Method getCheckBox = ReflectHelper.findMethodExactIfExists(checkCell.getClass(), "getCheckBox");
            if (getCheckBox != null) {
                Object sw = getCheckBox.invoke(checkCell);
                if (sw != null) {
                    Method isChecked = ReflectHelper.findMethodExactIfExists(sw.getClass(), "isChecked");
                    if (isChecked != null) {
                        Object res = isChecked.invoke(sw);
                        if (res instanceof Boolean) return (Boolean) res;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static void wrapItemClickListener(Object listView, Object activity, ActivityState state) {
        try {
            Object origListener = null;
            Class<?> listenerIface = null;
            Method setter = null;
            Field listenerField = null;

            Method getter = ReflectHelper.findMethodExactIfExists(listView.getClass(), "getOnItemClickListener");
            if (getter != null) {
                origListener = getter.invoke(listView);
                Class<?> ret = getter.getReturnType();
                if (origListener != null && ret.isInterface()) {
                    listenerIface = ret;
                    setter = ReflectHelper.findMethodExactIfExists(
                            listView.getClass(), "setOnItemClickListener", listenerIface);
                }
            }

            if (origListener == null || listenerIface == null) {
                listenerField = ProxyScraperReflect.findListenerField(listView, void.class, true);
                if (listenerField == null) return;
                origListener = listenerField.get(listView);
                listenerIface = listenerField.getType();
                if (origListener == null || !listenerIface.isInterface()) return;
                setter = ProxyScraperReflect.findSingleArgVoidSetter(listView.getClass(), listenerIface);
            }

            final Object finalOrig = origListener;
            Object proxy = Proxy.newProxyInstance(
                    listenerIface.getClassLoader(),
                    new Class<?>[]{listenerIface},
                    (p, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return handleProxyObjectMethod(p, method, args);
                        }
                        if (args != null && isEnabled() && state.scrapeRow >= 0) {
                            Integer clickedPos = ProxyScraperReflect.extractFirstIntArg(args);
                            if (clickedPos != null) {
                                if (clickedPos == state.scrapeRow) {
                                    onScrapeClicked(activity, state);
                                    return null;
                                }
                                if (clickedPos == state.cleanDeadRow) {
                                    onCleanDeadClicked(activity, state);
                                    return null;
                                }
                            }
                        }
                        return forwardToOriginalListener(finalOrig, method, args);
                    });
            if (setter != null) {
                setter.invoke(listView, proxy);
            } else if (listenerField != null) {
                listenerField.set(listView, proxy);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void wrapItemLongClickListener(Object listView, Object activity, ActivityState state) {
        try {
            Class<?> lvCls = listView.getClass();
            Method selectedSetter = null;
            Class<?> selectedIface = null;
            Object selectedOrig = null;
            Field selectedField = null;

            Method fallbackSimpleSetter = null;
            Class<?> fallbackSimpleIface = null;

            for (Method m : lvCls.getMethods()) {
                if (!"setOnItemLongClickListener".equals(m.getName()) || m.getParameterTypes().length != 1) {
                    continue;
                }
                Class<?> iface = m.getParameterTypes()[0];
                if (!iface.isInterface()) continue;

                Object existing = ProxyScraperReflect.findInstanceFieldByType(listView, iface);
                if (existing != null) {
                    selectedSetter = m;
                    selectedIface = iface;
                    selectedOrig = existing;
                    break;
                }

                Method[] ifaceMethods = iface.getDeclaredMethods();
                if (ifaceMethods.length == 1 && ifaceMethods[0].getReturnType() == boolean.class) {
                    fallbackSimpleSetter = m;
                    fallbackSimpleIface = iface;
                }
            }

            if (selectedSetter == null) {
                selectedSetter = fallbackSimpleSetter;
                selectedIface = fallbackSimpleIface;
            }

            if (selectedSetter == null || selectedIface == null) {
                selectedField = ProxyScraperReflect.findListenerField(listView, boolean.class, true);
                if (selectedField == null) {
                    selectedField = ProxyScraperReflect.findListenerField(listView, boolean.class, false);
                }
                if (selectedField == null) return;
                selectedIface = selectedField.getType();
                selectedOrig = selectedField.get(listView);
                selectedSetter = ProxyScraperReflect.findSingleArgVoidSetter(lvCls, selectedIface);
            }
            if (selectedIface == null || (selectedSetter == null && selectedField == null)) return;

            final Object finalOrig = selectedOrig;
            Object proxy = Proxy.newProxyInstance(
                    selectedIface.getClassLoader(),
                    new Class<?>[]{selectedIface},
                    (p, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            return handleProxyObjectMethod(p, method, args);
                        }
                        if (method.getReturnType() == boolean.class
                                && args != null
                                && isEnabled()
                                && state.scrapeRow >= 0) {
                            Integer clickedPos = ProxyScraperReflect.extractFirstIntArg(args);
                            if (clickedPos != null) {
                                if (clickedPos == state.scrapeRow) {
                                    openConfigSheetFromProxyList(activity, state);
                                    return Boolean.TRUE;
                                }
                                if (clickedPos == state.cleanDeadRow) {
                                    return Boolean.TRUE;
                                }
                            }
                        }
                        return forwardToOriginalListener(finalOrig, method, args);
                    });
            if (selectedSetter != null) {
                selectedSetter.invoke(listView, proxy);
            } else {
                selectedField.set(listView, proxy);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object handleProxyObjectMethod(Object proxy, Method method, Object[] args) {
        String name = method.getName();
        if ("equals".equals(name) && method.getParameterCount() == 1) {
            return args != null && proxy == args[0];
        }
        if ("hashCode".equals(name) && method.getParameterCount() == 0) {
            return System.identityHashCode(proxy);
        }
        if ("toString".equals(name) && method.getParameterCount() == 0) {
            return proxy.getClass().getName() + "@" + Integer.toHexString(System.identityHashCode(proxy));
        }
        return null;
    }

    private static Object forwardToOriginalListener(Object orig, Method method, Object[] args) throws Throwable {
        if (orig == null) {
            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
        }
        try {
            return method.invoke(orig, args);
        } catch (InvocationTargetException ite) {
            Throwable cause = ite.getCause();
            throw cause != null ? cause : ite;
        }
    }

    private static void openConfigSheetFromProxyList(Object activity, ActivityState state) {
        Context ctx = resolveToastContext(state);
        if (ctx == null) return;
        ProxyScraperSheet.show(ctx, () -> {
            boolean enabled = ProxyScraperConfig.isEnabled();
            if (ConfigManager.proxyScraper != null) {
                ConfigManager.proxyScraper.setEnable(enabled);
            }
            if (enabled != (state.scrapeRow >= 0)) {
                refreshProxyListActivity(activity, state);
            } else if (state.scrapeRow >= 0) {
                refreshRowUi(state, state.scrapeRow);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Feature #1: Remove dead (checked-unavailable) proxies
    // -------------------------------------------------------------------------

    private static void onCleanDeadClicked(Object activity, ActivityState state) {
        if (state.cleaning || state.scraping) return;
        state.cleaning = true;
        final Context ctx = resolveToastContext(state);
        ProxyScraperStore.cleanDeadProxiesChunked(CHUNK_SIZE, res -> {
            state.cleaning = false;
            state.lastDeadCount = ProxyScraperStore.countDeadProxies();
            if (!res.hadDead) {
                refreshRowUi(state, state.cleanDeadRow);
                if (ctx != null) AndroidHelpers.showToast(ctx, Translator.get(Keys.ProxyScraperNoDead));
                return;
            }
            if (!res.deleteSupported) return;

            refreshProxyListActivity(activity, state);
            if (res.removedCount > 0) {
                String msg = Translator.get(Keys.ProxyScraperDeadRemoved, res.removedCount);
                if (ctx != null) AndroidHelpers.showToast(ctx, msg);
            } else {
                if (ctx != null) AndroidHelpers.showToast(ctx, Translator.get(Keys.ProxyScraperNoDead));
            }
        });
    }

    public static VerifyHandle verifyChannel(String rawUsername, ChannelVerifyCallback callback) {
        final String cleaned = ProxyScraperConfig.normalizeChannelToken(rawUsername);
        if (cleaned == null) {
            MainThread.post(() -> {
                if (callback != null) {
                    callback.onResult(new ChannelVerifyResult(rawUsername != null ? rawUsername : "", VerifyStatus.NOT_FOUND, 0));
                }
            });
            return () -> {};
        }

        final int account = ProxyScraperMtproto.resolveAccountIndex(null);
        final long userId = ProxyScraperMtproto.resolveUserId(account);
        final Object connMgr = ProxyScraperMtproto.getConnectionsManagerInstance(account);
        if (connMgr == null) {
            MainThread.post(() -> {
                if (callback != null) {
                    callback.onResult(new ChannelVerifyResult(cleaned, VerifyStatus.NETWORK_ERROR, 0));
                }
            });
            return () -> {};
        }

        final AtomicBoolean done = new AtomicBoolean(false);
        final AtomicInteger activeReqId = new AtomicInteger(0);
        final Runnable timeoutTask = () -> {
            if (!done.compareAndSet(false, true)) return;
            ProxyScraperMtproto.cancelMtprotoRequest(connMgr, activeReqId.get());
            if (callback != null) {
                callback.onResult(new ChannelVerifyResult(cleaned, VerifyStatus.NETWORK_ERROR, 0));
            }
        };

        final VerifyHandle handle = () -> {
            if (done.compareAndSet(false, true)) {
                MainThread.removeCallbacks(timeoutTask);
                ProxyScraperMtproto.cancelMtprotoRequest(connMgr, activeReqId.get());
            }
        };

        final ChannelVerifyCallback complete = result -> MainThread.post(() -> {
            if (!done.compareAndSet(false, true)) return;
            MainThread.removeCallbacks(timeoutTask);
            if (callback != null) {
                callback.onResult(result);
            }
        });

        MainThread.postDelayed(timeoutTask, REQUEST_TIMEOUT_MS);

        ResolvedChannel cached = lookupCachedChannel(userId, cleaned);
        if (cached != null) {
            verifyChannelHistory(userId, connMgr, cleaned, cached, true, done, activeReqId, complete);
        } else {
            verifyChannelResolve(userId, connMgr, cleaned, done, activeReqId, complete);
        }
        return handle;
    }

    private static void verifyChannelResolve(
            long userId,
            Object connMgr,
            String cleaned,
            AtomicBoolean done,
            AtomicInteger activeReqId,
            ChannelVerifyCallback complete) {
        try {
            Object resolveReq = ProxyScraperMtproto.buildResolveUsernameRequest(cleaned);
            if (resolveReq == null) {
                complete.onResult(new ChannelVerifyResult(cleaned, VerifyStatus.NETWORK_ERROR, 0));
                return;
            }
            Object resolveDelegate = RequestDelegate.run((response, error) -> {
                if (done.get()) return;
                if (error != null || response == null) {
                    String errText = ProxyScraperMtproto.extractTlErrorText(error);
                    VerifyStatus status = ProxyScraperParser.isPermanentChannelError(errText)
                            ? VerifyStatus.NOT_FOUND
                            : VerifyStatus.NETWORK_ERROR;
                    Logger.w("ProxyScraper.verifyChannel(@" + cleaned + ") resolve failed: " + ProxyScraperMtproto.formatTlError(error));
                    complete.onResult(new ChannelVerifyResult(cleaned, status, 0));
                    return;
                }
                ResolvedChannel channel = ProxyScraperMtproto.extractChannelFromResolvedPeer(response);
                if (channel == null) {
                    complete.onResult(new ChannelVerifyResult(cleaned, VerifyStatus.NOT_FOUND, 0));
                    return;
                }
                String resolvedName = (channel.canonicalUsername != null && !channel.canonicalUsername.isEmpty())
                        ? channel.canonicalUsername
                        : cleaned;
                saveCachedChannel(userId, resolvedName, channel);
                if (!resolvedName.equalsIgnoreCase(cleaned)) {
                    saveCachedChannel(userId, cleaned, channel);
                }
                verifyChannelHistory(userId, connMgr, resolvedName, channel, false, done, activeReqId, complete);
            });
            int reqId = ProxyScraperMtproto.sendMtprotoRequest(connMgr, resolveReq, resolveDelegate);
            if (reqId < 0) {
                complete.onResult(new ChannelVerifyResult(cleaned, VerifyStatus.NETWORK_ERROR, 0));
            } else {
                trackVerifyRequest(connMgr, done, activeReqId, reqId);
            }
        } catch (Throwable t) {
            Logger.e(t);
            complete.onResult(new ChannelVerifyResult(cleaned, VerifyStatus.NETWORK_ERROR, 0));
        }
    }

    private static void verifyChannelHistory(
            long userId,
            Object connMgr,
            String username,
            ResolvedChannel channel,
            boolean allowCacheRetry,
            AtomicBoolean done,
            AtomicInteger activeReqId,
            ChannelVerifyCallback complete) {
        try {
            String resolvedName = (channel.canonicalUsername != null && !channel.canonicalUsername.isEmpty())
                    ? channel.canonicalUsername
                    : username;
            Object histReq = ProxyScraperMtproto.buildGetHistoryRequest(channel.channelId, channel.accessHash, HISTORY_LIMIT);
            if (histReq == null) {
                complete.onResult(new ChannelVerifyResult(resolvedName, VerifyStatus.NETWORK_ERROR, 0));
                return;
            }
            Object histDelegate = RequestDelegate.run((hResp, hErr) -> {
                if (done.get()) return;
                if (hErr != null || hResp == null) {
                    if (allowCacheRetry) {
                        evictCachedChannel(userId, username);
                        verifyChannelResolve(userId, connMgr, username, done, activeReqId, complete);
                        return;
                    }
                    String errText = ProxyScraperMtproto.extractTlErrorText(hErr);
                    VerifyStatus status = ProxyScraperParser.isPermanentChannelError(errText)
                            ? VerifyStatus.NOT_FOUND
                            : VerifyStatus.NETWORK_ERROR;
                    Logger.w("ProxyScraper.verifyChannel(@" + resolvedName + ") history failed: " + ProxyScraperMtproto.formatTlError(hErr));
                    complete.onResult(new ChannelVerifyResult(resolvedName, status, 0));
                    return;
                }
                List<?> messages = ProxyScraperMtproto.extractMessagesList(hResp);
                List<ScrapedProxy> scraped = ProxyScraperParser.extractProxiesFromMessages(messages, MAX_IMPORT_PER_SCRAPE);
                if (scraped.isEmpty()) {
                    complete.onResult(new ChannelVerifyResult(resolvedName, VerifyStatus.NO_PROXIES, 0));
                } else {
                    complete.onResult(new ChannelVerifyResult(resolvedName, VerifyStatus.OK, scraped.size()));
                }
            });
            int histReqId = ProxyScraperMtproto.sendMtprotoRequest(connMgr, histReq, histDelegate);
            if (histReqId < 0) {
                complete.onResult(new ChannelVerifyResult(resolvedName, VerifyStatus.NETWORK_ERROR, 0));
            } else {
                trackVerifyRequest(connMgr, done, activeReqId, histReqId);
            }
        } catch (Throwable t) {
            Logger.e(t);
            complete.onResult(new ChannelVerifyResult(username, VerifyStatus.NETWORK_ERROR, 0));
        }
    }

    private static void trackVerifyRequest(
            Object connMgr, AtomicBoolean done, AtomicInteger activeReqId, int reqId) {
        if (reqId <= 0) return;
        if (done.get()) {
            ProxyScraperMtproto.cancelMtprotoRequest(connMgr, reqId);
            return;
        }
        activeReqId.set(reqId);
        if (done.get() && activeReqId.compareAndSet(reqId, 0)) {
            ProxyScraperMtproto.cancelMtprotoRequest(connMgr, reqId);
        }
    }

    // -------------------------------------------------------------------------
    // Native MTProto multi-channel scrape (parallel waves + per-channel timeout)
    // -------------------------------------------------------------------------

    private static void onScrapeClicked(Object activity, ActivityState state) {
        if (state.scraping || state.cleaning) return;
        int account = ProxyScraperMtproto.resolveAccountIndex(activity);
        Object connMgr = ProxyScraperMtproto.getConnectionsManagerInstance(account);
        if (connMgr == null) {
            if (resolveToastContext(state) != null) AndroidHelpers.showToast(resolveToastContext(state), Translator.get(Keys.ProxyScraperFailed));
            return;
        }

        List<String> channels = getConfiguredChannels();
        long userId = ProxyScraperMtproto.resolveUserId(account);
        Set<String> existingKeys = ProxyScraperStore.collectExistingProxyKeys();
        int maxCount = ProxyScraperConfig.getMaxCount();
        int fetchMode = ProxyScraperConfig.getFetchMode();

        state.scraping = true;
        ScrapeSession session = new ScrapeSession(
                account, userId, connMgr, activity, state, channels, existingKeys, maxCount, fetchMode);

        int waves = (channels.size() + session.maxConcurrency - 1) / session.maxConcurrency;
        long totalTimeoutMs = Math.min(MAX_SESSION_TIMEOUT_MS, Math.max(REQUEST_TIMEOUT_MS, waves * PER_CHANNEL_TIMEOUT_MS + 4_000L));
        MainThread.postDelayed(session.timeoutTask, totalTimeoutMs);

        session.dispatchMore();
    }

    private static void startChannelScrapeTask(ScrapeSession session, int index) {
        if (session.completed.get()) return;
        String username = session.channels.get(index);
        ChannelTask task = new ChannelTask(session, index, username);
        MainThread.postDelayed(task.timeoutRunnable, PER_CHANNEL_TIMEOUT_MS);

        ResolvedChannel cached = lookupCachedChannel(session.userId, username);
        if (cached != null) {
            fetchChannelHistory(task, cached, true);
        } else {
            resolveChannelAndFetch(task);
        }
    }

    private static void resolveChannelAndFetch(ChannelTask task) {
        try {
            Object req = ProxyScraperMtproto.buildResolveUsernameRequest(task.username);
            if (req == null) {
                Logger.w("ProxyScraper: failed building TL_contacts_resolveUsername");
                task.settle(null, false, false);
                return;
            }
            Object delegate = RequestDelegate.run((response, error) -> {
                if (task.done.get() || task.session.completed.get()) return;
                if (error != null || response == null) {
                    Logger.w("ProxyScraper: resolveUsername(@" + task.username + ") failed: " + ProxyScraperMtproto.formatTlError(error));
                    boolean dead = ProxyScraperParser.isPermanentChannelError(ProxyScraperMtproto.extractTlErrorText(error));
                    task.settle(null, false, dead);
                    return;
                }
                ResolvedChannel channel = ProxyScraperMtproto.extractChannelFromResolvedPeer(response);
                if (channel == null) {
                    Logger.w("ProxyScraper: could not extract channel @" + task.username);
                    task.settle(null, false, true);
                    return;
                }
                saveCachedChannel(task.session.userId, task.username, channel);
                fetchChannelHistory(task, channel, false);
            });
            int reqId = ProxyScraperMtproto.sendMtprotoRequest(task.session.connMgr, req, delegate);
            if (reqId < 0) {
                task.settle(null, false, false);
            } else {
                task.setActiveRequest(reqId);
            }
        } catch (Throwable t) {
            Logger.e(t);
            task.settle(null, false, false);
        }
    }

    private static void fetchChannelHistory(ChannelTask task, ResolvedChannel channel, boolean allowCacheRetry) {
        try {
            Object req = ProxyScraperMtproto.buildGetHistoryRequest(channel.channelId, channel.accessHash, task.session.perChannelLimit);
            if (req == null) {
                Logger.w("ProxyScraper: failed building TL_messages_getHistory");
                task.settle(null, false, false);
                return;
            }
            Object delegate = RequestDelegate.run((response, error) -> {
                if (task.done.get() || task.session.completed.get()) return;
                if (error != null || response == null) {
                    if (allowCacheRetry) {
                        evictCachedChannel(task.session.userId, task.username);
                        resolveChannelAndFetch(task);
                        return;
                    }
                    Logger.w("ProxyScraper: getHistory(@" + task.username + ") failed: " + ProxyScraperMtproto.formatTlError(error));
                    boolean dead = ProxyScraperParser.isPermanentChannelError(ProxyScraperMtproto.extractTlErrorText(error));
                    task.settle(null, false, dead);
                    return;
                }

                List<?> messages = ProxyScraperMtproto.extractMessagesList(response);
                // Extract plenty per channel so already-saved proxies don't starve fresh ones
                int extractCap = Math.max(task.session.maxCount * 2, 60);
                List<ScrapedProxy> scraped = ProxyScraperParser.extractProxiesFromMessages(messages, extractCap);
                boolean shouldPrune = false;
                if (scraped.isEmpty()) {
                    shouldPrune = ProxyScraperConfig.recordSoftMissAndShouldPrune(task.username);
                } else {
                    ProxyScraperConfig.clearSoftMisses(task.username);
                }
                task.settle(scraped, true, shouldPrune);
            });
            int reqId = ProxyScraperMtproto.sendMtprotoRequest(task.session.connMgr, req, delegate);
            if (reqId < 0) {
                task.settle(null, false, false);
            } else {
                task.setActiveRequest(reqId);
            }
        } catch (Throwable t) {
            Logger.e(t);
            task.settle(null, false, false);
        }
    }

    private static void refreshProxyListActivity(Object activity, ActivityState state) {
        try {
            if (cachedUpdateRowsMethod != null && activity != null) {
                cachedUpdateRowsMethod.setAccessible(true);
                if (cachedUpdateRowsMethod.getParameterTypes().length == 2) {
                    cachedUpdateRowsMethod.invoke(activity, Boolean.TRUE, Boolean.FALSE);
                } else {
                    cachedUpdateRowsMethod.invoke(activity, Boolean.TRUE);
                }
                return;
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
        refreshRowUi(state, state.scrapeRow);
    }

    private static void refreshRowUi(ActivityState state, int rowPos) {
        if (state == null || rowPos < 0) return;
        // Prefer updating the visible injected View directly to avoid RecyclerView full-relayout flicker
        Object lv = state.getListView();
        Object adapter = state.getListAdapter();
        String expectedKind = rowPos == state.scrapeRow
                ? ROW_KIND_SCRAPE
                : (rowPos == state.cleanDeadRow ? ROW_KIND_CLEAN_DEAD : null);
        if (expectedKind != null && lv instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) lv;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (expectedKind.equals(child.getTag(TAG_INJECTED_ROW))) {
                    if (ROW_KIND_SCRAPE.equals(expectedKind)) {
                        bindScrapeRowView(child, state);
                    } else {
                        bindCleanDeadRowView(child, adapter, state);
                    }
                    return;
                }
            }
        }
        if (adapter == null) return;
        try {
            ProxyScraperReflect.AdapterMethods am = ProxyScraperReflect.getCachedAdapterMethods(adapter.getClass());
            if (am != null && am.notifyItemChanged != null) {
                am.notifyItemChanged.invoke(adapter, rowPos);
                return;
            }
            ProxyScraperReflect.invokeNotifyDataSetChanged(adapter);
        } catch (Throwable ignored) {}
    }

    private static Context resolveToastContext(ActivityState state) {
        if (state != null) {
            Object lv = state.getListView();
            if (lv instanceof View) {
                Context c = ((View) lv).getContext();
                if (c != null) return c;
            }
        }
        Context act = Utils.getCurrentActivity();
        return act != null ? act : HostApplicationContext.getApplicationContext();
    }

    private static ActivityState getOrCreateState(Object activity) {
        synchronized (ACTIVITY_STATES) {
            ActivityState s = ACTIVITY_STATES.get(activity);
            if (s == null) {
                s = new ActivityState();
                ACTIVITY_STATES.put(activity, s);
            }
            return s;
        }
    }

    private static int readUseProxyRow(Object activity) {
        if (cachedUseProxyRowField != null) {
            try {
                return cachedUseProxyRowField.getInt(activity);
            } catch (Throwable ignored) {}
        }
        // Fallback: accept row==0 only when uniquely identified among row fields
        Field zeroField = null;
        int zeroCount = 0;
        for (Field f : cachedRowFields) {
            try {
                if (f.getInt(activity) == 0) {
                    zeroField = f;
                    zeroCount++;
                }
            } catch (Throwable ignored) {}
        }
        if (zeroCount == 1 && zeroField != null) {
            cachedUseProxyRowField = zeroField;
            return 0;
        }
        return -1;
    }
}
