package com.magiii.televipnext.core.logging;

import android.os.Handler;
import android.os.Process;

import com.magiii.televipnext.core.utils.HostApplicationContext;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;

/**
 * Bounded, privacy-sanitized ring buffer for recent TeleVip Next warnings and errors.
 * Collapses consecutive duplicate errors into repeat counters ({@code ×N}) so burst loops
 * never evict earlier root-cause errors, and persists asynchronously to
 * {@code TeleVipNext/recent_errors.log} so errors survive crashes and app restarts.
 */
public final class DiagnosticLogBuffer {

    public static final String LOG_FILE_NAME = "recent_errors.log";
    public static final int MAX_ENTRIES = 120;
    public static final int MAX_ENTRY_CHARS = 2400;
    public static final int MAX_TOTAL_BYTES = 128 * 1024;
    private static final int MAX_BREADCRUMBS = 32;
    private static final int MAX_STACK_FRAMES = 18;
    private static final long FLUSH_DEBOUNCE_MS = 1500L;

    private static final Pattern ENTRY_HEADER_PATTERN =
            Pattern.compile("^\\[(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2})\\] (\\[[EW]\\] .*)$");
    private static final Pattern REPEAT_SUFFIX_PATTERN =
            Pattern.compile("^(.*?)  \\(\u00D7(\\d+), last (\\d{2}:\\d{2}:\\d{2})\\)$");
    private static final Pattern BOT_TOKEN_PATTERN =
            Pattern.compile("\\b\\d{6,12}:[A-Za-z0-9_-]{25,}\\b");
    private static final Pattern OPENAI_KEY_PATTERN =
            Pattern.compile("\\b(?:sk-ant-|sk-or-|sk-|gsk_|gsk-|xai-|csk-|hf_)[A-Za-z0-9_-]{12,}\\b|\\bAIza[0-9A-Za-z_-]{20,}\\b");
    private static final Pattern BEARER_TOKEN_PATTERN =
            Pattern.compile("(?i)((?:(?:Bearer|DeepL-Auth-Key)\\s+|(?:x-api-key|x-goog-api-key|authorization)\\s*[:=]\\s*))[^\\s\"']+");
    private static final Pattern QUERY_SECRET_PATTERN =
            Pattern.compile("(?i)([?&](?:api_?key|key|token|secret)=)[^&\\s]+");
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("(?<![\\w+])\\+(?:\\d[\\s().-]*){7,14}\\d\\b");
    private static final Pattern TG_USER_URI_PATTERN =
            Pattern.compile("(?i)tg://(?:user\\?id=|openmessage\\?user_id=)-?\\d+");
    private static final Pattern ENDPOINT_IP_PATTERN =
            Pattern.compile("(?:\\[[0-9a-fA-F:]{3,}\\]:\\d{1,5}|(?<![.\\d])(?:\\d{1,3}\\.){3}\\d{1,3}:\\d{1,5}|/(?:\\d{1,3}\\.){3}\\d{1,3}|(?<![.\\d])(?:192\\.168|127\\.0)\\.\\d{1,3}\\.\\d{1,3})\\b");

    private static final class LogEntry {
        final String firstTimestamp; // yyyy-MM-dd HH:mm:ss
        final String body;           // "[E] msg\n  at ..." (without repeat suffix)
        String lastTime;             // HH:mm:ss
        int repeatCount;
        String cachedRendered;
        int cachedBytes;

        LogEntry(String firstTimestamp, String body, String lastTime, int repeatCount) {
            this.firstTimestamp = firstTimestamp;
            this.body = body;
            this.lastTime = lastTime;
            this.repeatCount = Math.max(1, repeatCount);
            rebuildCache();
        }

        void incrementRepeat(int delta, String newLastTime) {
            this.repeatCount += Math.max(1, delta);
            if (newLastTime != null && !newLastTime.isEmpty()) {
                this.lastTime = newLastTime;
            }
            rebuildCache();
        }

        private void rebuildCache() {
            if (repeatCount <= 1) {
                cachedRendered = "[" + firstTimestamp + "] " + body;
            } else {
                String suffix = "  (\u00D7" + repeatCount + ", last " + lastTime + ")";
                int nl = body.indexOf('\n');
                if (nl < 0) {
                    cachedRendered = "[" + firstTimestamp + "] " + body + suffix;
                } else {
                    cachedRendered = "[" + firstTimestamp + "] "
                            + body.substring(0, nl) + suffix + body.substring(nl);
                }
            }
            cachedBytes = cachedRendered.getBytes(StandardCharsets.UTF_8).length + 2;
        }
    }

    private static final DiagnosticLogBuffer DEFAULT = new DiagnosticLogBuffer(null, true);
    private static final ThreadLocal<Boolean> REENTRANT_GUARD = new ThreadLocal<>();
    private static final ThreadLocal<SimpleDateFormat> FULL_TS_FMT =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US));
    private static final ThreadLocal<SimpleDateFormat> TIME_ONLY_FMT =
            ThreadLocal.withInitial(() -> new SimpleDateFormat("HH:mm:ss", Locale.US));
    private static final class CrashDispatchState {
        boolean recorded = false;
        final IdentityHashMap<Thread.UncaughtExceptionHandler, Boolean> visited = new IdentityHashMap<>(4);
    }

    private static final class CrashHandlerWrapper implements Thread.UncaughtExceptionHandler {
        final Thread.UncaughtExceptionHandler delegate;

        CrashHandlerWrapper(Thread.UncaughtExceptionHandler delegate) {
            this.delegate = delegate;
        }

        @Override
        public void uncaughtException(Thread thread, Throwable throwable) {
            CrashDispatchState state = CRASH_DISPATCH.get();
            boolean rootEntry = (state == null);
            if (rootEntry) {
                state = new CrashDispatchState();
                CRASH_DISPATCH.set(state);
            }
            try {
                if (!state.recorded) {
                    state.recorded = true;
                    try {
                        String threadName = thread != null ? thread.getName() : "unknown";
                        DEFAULT.record("E", "[CRASH] Uncaught exception on thread " + threadName, throwable);
                        DEFAULT.flushNow();
                    } catch (Throwable ignored) {}
                }
                if (state.visited.put(this, Boolean.TRUE) != null) {
                    Thread.UncaughtExceptionHandler fallback = rootCrashDelegate;
                    if (fallback != null && !(fallback instanceof CrashHandlerWrapper)
                            && state.visited.put(fallback, Boolean.TRUE) == null) {
                        fallback.uncaughtException(thread, throwable);
                    }
                    return;
                }
                if (delegate != null && state.visited.get(delegate) == null) {
                    if (!(delegate instanceof CrashHandlerWrapper)) {
                        state.visited.put(delegate, Boolean.TRUE);
                    }
                    delegate.uncaughtException(thread, throwable);
                }
            } finally {
                if (rootEntry) {
                    CRASH_DISPATCH.remove();
                }
            }
        }
    }

    private static final ThreadLocal<CrashDispatchState> CRASH_DISPATCH = new ThreadLocal<>();
    private static volatile CrashHandlerWrapper installedCrashWrapper;
    private static volatile Thread.UncaughtExceptionHandler rootCrashDelegate;
    private static volatile boolean crashHandlerRechained = false;
    private static volatile String crashHandlerOverwrittenBy = "";
    private static final long SESSION_START_MS = System.currentTimeMillis();

    private final Object lock = new Object();
    private final Object fileLock = new Object();
    private final ArrayDeque<LogEntry> entries = new ArrayDeque<>();
    private final ArrayDeque<String> breadcrumbs = new ArrayDeque<>();
    private final File explicitFile;
    private final boolean asyncPersistence;
    private volatile File cachedResolvedFile;
    private int totalBytes = 0;
    private boolean loadedFromDisk = false;
    private boolean flushScheduled = false;
    private volatile boolean asyncLoadInFlight = false;

    /**
     * Creates a buffer backed by {@code explicitFile}. When {@code asyncPersistence} is {@code false}
     * (used in unit tests), disk writes are performed synchronously on the calling thread.
     */
    public DiagnosticLogBuffer(File explicitFile, boolean asyncPersistence) {
        this.explicitFile = explicitFile;
        this.asyncPersistence = asyncPersistence;
    }

    public static DiagnosticLogBuffer getDefault() {
        return DEFAULT;
    }

    public static long getSessionStartMs() {
        return SESSION_START_MS;
    }

    /**
     * Installs (or re-chains if overwritten by host initialization) a {@link Thread.UncaughtExceptionHandler}
     * that synchronously persists uncaught crash stack traces to {@code recent_errors.log} before
     * delegating to the previous handler.
     */
    public static synchronized void installCrashHandler() {
        try {
            Thread.UncaughtExceptionHandler current = Thread.getDefaultUncaughtExceptionHandler();
            if (installedCrashWrapper == null) {
                rootCrashDelegate = (current instanceof CrashHandlerWrapper) ? null : current;
                CrashHandlerWrapper wrapper = new CrashHandlerWrapper(current);
                installedCrashWrapper = wrapper;
                Thread.setDefaultUncaughtExceptionHandler(wrapper);
                DEFAULT.preloadAsync();
                return;
            }

            if (current != installedCrashWrapper) {
                String cls = current != null ? current.getClass().getSimpleName() : "null";
                crashHandlerOverwrittenBy = cls;
                crashHandlerRechained = true;
                CrashHandlerWrapper rechained = new CrashHandlerWrapper(current);
                installedCrashWrapper = rechained;
                Thread.setDefaultUncaughtExceptionHandler(rechained);
                recordBreadcrumbDefault("CrashHandler", "Re-chained after override (" + cls + ")");
            }
        } catch (Throwable ignored) {}
    }

    static synchronized void resetCrashHandlerForTests(Thread.UncaughtExceptionHandler restore) {
        installedCrashWrapper = null;
        rootCrashDelegate = null;
        crashHandlerRechained = false;
        crashHandlerOverwrittenBy = "";
        CRASH_DISPATCH.remove();
        Thread.setDefaultUncaughtExceptionHandler(restore);
    }

    public static String getCrashHandlerStatus() {
        if (installedCrashWrapper == null) {
            return "NotInstalled";
        }
        try {
            Thread.UncaughtExceptionHandler current = Thread.getDefaultUncaughtExceptionHandler();
            if (current == installedCrashWrapper) {
                return crashHandlerRechained ? "Re-chained (" + crashHandlerOverwrittenBy + ")" : "Active";
            }
            return "Overwritten (" + (current != null ? current.getClass().getSimpleName() : "null") + ")";
        } catch (Throwable ignored) {
            return crashHandlerRechained ? "Re-chained" : "Active";
        }
    }

    public void preloadAsync() {
        synchronized (lock) {
            ensureLoadedLocked(false);
        }
    }

    public static void recordBreadcrumbDefault(String tag, String detail) {
        try {
            DEFAULT.recordBreadcrumb(tag, detail);
        } catch (Throwable ignored) {}
    }

    public void recordBreadcrumb(String tag, String detail) {
        if (tag == null || tag.trim().isEmpty()) return;
        try {
            String ts = TIME_ONLY_FMT.get().format(new Date());
            String cleanDetail = detail != null ? sanitize(detail.trim()) : "";
            String line = cleanDetail.isEmpty()
                    ? ("[" + ts + "] " + tag.trim())
                    : ("[" + ts + "] " + tag.trim() + ": " + cleanDetail);
            if (line.length() > 240) {
                line = line.substring(0, 237) + "...";
            }
            synchronized (lock) {
                breadcrumbs.addLast(line);
                while (breadcrumbs.size() > MAX_BREADCRUMBS) {
                    breadcrumbs.pollFirst();
                }
            }
        } catch (Throwable ignored) {}
    }

    public List<String> getBreadcrumbs() {
        synchronized (lock) {
            return new ArrayList<>(breadcrumbs);
        }
    }

    public static void recordDefault(String level, String message, Throwable throwable) {
        try {
            DEFAULT.record(level, message, throwable);
        } catch (Throwable ignored) {}
    }

    static void recordDefaultSanitized(
            String level, String preSanitizedMessage, Throwable throwable, boolean messageIsSanitizedThrowable) {
        try {
            DEFAULT.recordAtInternal(
                    System.currentTimeMillis(), level, preSanitizedMessage, throwable, true, messageIsSanitizedThrowable);
        } catch (Throwable ignored) {}
    }

    public void record(String level, String message, Throwable throwable) {
        recordAt(System.currentTimeMillis(), level, message, throwable);
    }

    public void recordAt(long timestampMs, String level, String message, Throwable throwable) {
        recordAtInternal(timestampMs, level, message, throwable, false, false);
    }

    private void recordAtInternal(
            long timestampMs,
            String level,
            String message,
            Throwable throwable,
            boolean messagePreSanitized,
            boolean messageIsSanitizedThrowable) {
        if (Boolean.TRUE.equals(REENTRANT_GUARD.get())) return;
        REENTRANT_GUARD.set(Boolean.TRUE);
        try {
            LogEntry entry = buildLogEntry(
                    timestampMs, level, message, throwable, messagePreSanitized, messageIsSanitizedThrowable);
            if (entry == null) return;

            synchronized (lock) {
                ensureLoadedLocked(false);
                addEntryLocked(entry);
                scheduleFlushLocked();
            }
        } catch (Throwable ignored) {
        } finally {
            REENTRANT_GUARD.remove();
        }
    }

    public List<String> getEntries() {
        synchronized (lock) {
            ensureLoadedLocked(false);
            return renderSnapshotLocked();
        }
    }

    public int getEntryCount() {
        synchronized (lock) {
            ensureLoadedLocked(false);
            return entries.size();
        }
    }

    public File getResolvedLogFile() {
        return resolveLogFile();
    }

    public void clear() {
        File target;
        synchronized (lock) {
            entries.clear();
            totalBytes = 0;
            loadedFromDisk = true;
            flushScheduled = false;
            target = resolveLogFile();
        }
        if (target == null) return;
        if (asyncPersistence) {
            Handler h = tryGetStorageHandler();
            if (h != null) {
                h.post(() -> {
                    synchronized (fileLock) {
                        deleteQuietly(target);
                    }
                });
                return;
            }
        }
        synchronized (fileLock) {
            deleteQuietly(target);
        }
    }

    /** Flushes current buffer contents immediately to disk (primarily for tests / shutdown). */
    public void flushNow() {
        List<String> snapshot;
        File target;
        synchronized (lock) {
            ensureLoadedLocked(true);
            flushScheduled = false;
            target = resolveLogFile();
            if (target == null) return;
            snapshot = renderSnapshotLocked();
        }
        writeSnapshotToFile(target, snapshot);
    }

    /** Redacts bot tokens, API keys, bearer/DeepL credentials, URL secrets, tg:// user IDs, endpoint IPs, and phone numbers. */
    public static String sanitize(String input) {
        if (input == null || input.isEmpty()) return "";
        String out = BOT_TOKEN_PATTERN.matcher(input).replaceAll("[REDACTED_TOKEN]");
        out = OPENAI_KEY_PATTERN.matcher(out).replaceAll("[REDACTED_KEY]");
        out = BEARER_TOKEN_PATTERN.matcher(out).replaceAll("$1[REDACTED]");
        out = QUERY_SECRET_PATTERN.matcher(out).replaceAll("$1[REDACTED]");
        out = TG_USER_URI_PATTERN.matcher(out).replaceAll("tg://user?id=[ID]");
        out = ENDPOINT_IP_PATTERN.matcher(out).replaceAll("[IP]");
        out = PHONE_PATTERN.matcher(out).replaceAll("[REDACTED_PHONE]");
        return out;
    }

    private static LogEntry buildLogEntry(
            long timestampMs,
            String level,
            String message,
            Throwable throwable,
            boolean messagePreSanitized,
            boolean messageIsSanitizedThrowable) {
        String normalizedLevel = "W".equalsIgnoreCase(level) ? "W" : "E";
        Date now = new Date(timestampMs);
        String fullTs = FULL_TS_FMT.get().format(now);
        String timeOnly = fullTs.length() >= 19 ? fullTs.substring(11, 19) : fullTs;

        StringBuilder body = new StringBuilder();
        body.append('[').append(normalizedLevel).append("] ");

        String trimmed = message != null ? message.trim() : "";
        String cleanMsg = trimmed.isEmpty() ? "" : (messagePreSanitized ? trimmed : sanitize(trimmed));
        if (!cleanMsg.isEmpty()) {
            body.append(cleanMsg);
        } else if (throwable != null) {
            body.append(sanitize(String.valueOf(throwable)));
        } else {
            return null;
        }

        if (throwable != null) {
            if (!cleanMsg.isEmpty() && !messageIsSanitizedThrowable) {
                body.append('\n').append(sanitize(String.valueOf(throwable)));
            }
            appendStackFrames(body, throwable, MAX_STACK_FRAMES);
            Throwable cause = throwable.getCause();
            if (cause != null && cause != throwable) {
                body.append("\nCaused by: ").append(sanitize(String.valueOf(cause)));
                appendStackFrames(body, cause, 8);
            }
        }

        int maxBodyChars = MAX_ENTRY_CHARS - 24;
        if (body.length() > maxBodyChars) {
            body.setLength(maxBodyChars - 16);
            body.append("\n... (truncated)");
        }
        return new LogEntry(fullTs, body.toString(), timeOnly, 1);
    }

    private static LogEntry parsePersistedEntry(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        int nl = raw.indexOf('\n');
        String firstLine = nl < 0 ? raw : raw.substring(0, nl);
        String rest = nl < 0 ? "" : raw.substring(nl);

        Matcher header = ENTRY_HEADER_PATTERN.matcher(firstLine);
        if (!header.matches()) return null;

        String fullTs = header.group(1);
        String firstBodyLine = header.group(2);
        String lastTime = fullTs != null && fullTs.length() >= 19 ? fullTs.substring(11, 19) : "";
        int repeatCount = 1;

        if (firstBodyLine != null) {
            Matcher rep = REPEAT_SUFFIX_PATTERN.matcher(firstBodyLine);
            if (rep.matches()) {
                firstBodyLine = rep.group(1);
                try {
                    repeatCount = Math.max(1, Integer.parseInt(rep.group(2)));
                } catch (NumberFormatException ignored) {
                    repeatCount = 1;
                }
                if (rep.group(3) != null) {
                    lastTime = rep.group(3);
                }
            }
        }
        return new LogEntry(fullTs, (firstBodyLine != null ? firstBodyLine : "") + rest, lastTime, repeatCount);
    }

    private static void appendStackFrames(StringBuilder sb, Throwable t, int maxFrames) {
        StackTraceElement[] frames = t.getStackTrace();
        if (frames == null || frames.length == 0) return;
        int limit = Math.min(frames.length, maxFrames);
        for (int i = 0; i < limit; i++) {
            sb.append("\n  at ").append(frames[i]);
        }
        if (frames.length > limit) {
            sb.append("\n  ... ").append(frames.length - limit).append(" more");
        }
    }

    private void addEntryLocked(LogEntry entry) {
        LogEntry last = entries.peekLast();
        if (last != null && last.body.equals(entry.body)) {
            int oldBytes = last.cachedBytes;
            last.incrementRepeat(entry.repeatCount, entry.lastTime);
            totalBytes += (last.cachedBytes - oldBytes);
        } else {
            entries.addLast(entry);
            totalBytes += entry.cachedBytes;
        }
        while (entries.size() > MAX_ENTRIES || (totalBytes > MAX_TOTAL_BYTES && entries.size() > 1)) {
            LogEntry removed = entries.pollFirst();
            if (removed != null) {
                totalBytes -= removed.cachedBytes;
            }
        }
        if (totalBytes < 0) totalBytes = 0;
    }

    private List<String> renderSnapshotLocked() {
        List<String> out = new ArrayList<>(entries.size());
        for (LogEntry entry : entries) {
            out.add(entry.cachedRendered);
        }
        return out;
    }

    private static boolean isAndroidMainThread() {
        return com.magiii.televipnext.core.utils.MainThread.isMainThread();
    }

    private void ensureLoadedLocked(boolean forceSync) {
        if (loadedFromDisk) return;
        File file = resolveLogFile();
        if (file == null) return;
        if (!forceSync && asyncPersistence && isAndroidMainThread()) {
            Handler h = tryGetStorageHandler();
            if (h != null) {
                if (!asyncLoadInFlight) {
                    asyncLoadInFlight = true;
                    h.post(() -> {
                        synchronized (lock) {
                            asyncLoadInFlight = false;
                            if (!loadedFromDisk) {
                                loadFromDiskLocked(file);
                            }
                        }
                    });
                }
                return;
            }
        }
        loadFromDiskLocked(file);
    }

    private void loadFromDiskLocked(File file) {
        loadedFromDisk = true;
        if (!file.isFile() || file.length() <= 0L) {
            if (!entries.isEmpty()) {
                scheduleFlushLocked();
            }
            return;
        }

        List<LogEntry> loaded = readEntriesFromFile(file);
        if (loaded.isEmpty()) return;
        List<LogEntry> inMemory = entries.isEmpty() ? null : new ArrayList<>(entries);
        entries.clear();
        totalBytes = 0;
        for (LogEntry item : loaded) {
            addEntryLocked(item);
        }
        if (inMemory != null) {
            for (LogEntry item : inMemory) {
                addEntryLocked(item);
            }
            scheduleFlushLocked();
        }
    }

    private void scheduleFlushLocked() {
        File target = resolveLogFile();
        if (target == null) return;

        if (!asyncPersistence) {
            writeSnapshotToFile(target, renderSnapshotLocked());
            return;
        }
        if (flushScheduled) return;
        Handler h = tryGetStorageHandler();
        if (h == null) return;
        flushScheduled = true;
        h.postDelayed(this::flushNow, FLUSH_DEBOUNCE_MS);
    }

    private File resolveLogFile() {
        if (explicitFile != null) return explicitFile;
        File cached = cachedResolvedFile;
        if (cached != null) return cached;
        boolean alreadyGuarded = Boolean.TRUE.equals(REENTRANT_GUARD.get());
        if (!alreadyGuarded) REENTRANT_GUARD.set(Boolean.TRUE);
        try {
            if (HostApplicationContext.peekApplicationContext() == null) return null;
            File dir = ModuleStorage.getStorageFile();
            if (dir == null) return null;
            File resolved = new File(dir, LOG_FILE_NAME);
            cachedResolvedFile = resolved;
            return resolved;
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (!alreadyGuarded) REENTRANT_GUARD.remove();
        }
    }

    private static Handler tryGetStorageHandler() {
        try {
            return ModuleStorage.getStorage();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private List<LogEntry> readEntriesFromFile(File file) {
        List<LogEntry> out = new ArrayList<>();
        synchronized (fileLock) {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
                StringBuilder current = null;
                String line;
                while ((line = reader.readLine()) != null) {
                    if (ENTRY_HEADER_PATTERN.matcher(line).matches()) {
                        if (current != null && current.length() > 0) {
                            LogEntry parsed = parsePersistedEntry(current.toString());
                            if (parsed != null) out.add(parsed);
                        }
                        current = new StringBuilder(line);
                    } else if (current != null) {
                        current.append('\n').append(line);
                    }
                }
                if (current != null && current.length() > 0) {
                    LogEntry parsed = parsePersistedEntry(current.toString());
                    if (parsed != null) out.add(parsed);
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private void writeSnapshotToFile(File target, List<String> snapshot) {
        synchronized (fileLock) {
            try {
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    parent.mkdirs();
                }
                if (snapshot.isEmpty()) {
                    deleteQuietly(target);
                    return;
                }
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < snapshot.size(); i++) {
                    if (i > 0) sb.append('\n');
                    sb.append(snapshot.get(i));
                }
                sb.append('\n');

                File tmp = new File(parent,
                        target.getName() + "." + safeProcessId() + "." + Thread.currentThread().getId() + ".tmp");
                try (FileOutputStream fos = new FileOutputStream(tmp)) {
                    fos.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                    fos.flush();
                }
                if (!tmp.renameTo(target)) {
                    if (target.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        target.delete();
                    }
                    if (!tmp.renameTo(target)) {
                        //noinspection ResultOfMethodCallIgnored
                        tmp.delete();
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private static String safeProcessId() {
        try {
            return "pid" + Process.myPid();
        } catch (Throwable ignored) {
            return "jvm";
        }
    }

    private static void deleteQuietly(File file) {
        try {
            if (file != null && file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        } catch (Throwable ignored) {}
    }
}
