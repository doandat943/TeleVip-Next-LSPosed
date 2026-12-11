package com.magiii.televipnext.features.filters;

import android.os.Handler;
import android.os.Looper;

import com.magiii.televipnext.BuildConfig;

import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ImportResult;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.logging.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Local file (.txt / .json) and remote URL Anti-AD wordlist importer for Message Filters (FR-063).
 */
public final class FilterListImporter {

    public static final int MAX_REMOTE_BYTES = 256 * 1024;
    private static final int TOKENS_PER_BATCH_RULE = 15;

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final ExecutorService IO_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "tv-filter-import");
        t.setDaemon(true);
        return t;
    });

    private static final class MainHandlerHolder {
        static final Handler INSTANCE = new Handler(Looper.getMainLooper());
    }

    private FilterListImporter() {}

    /**
     * Parses a plain-text Anti-AD wordlist (one keyword or /regex/ per line, ignoring comments
     * starting with {@code #}, {@code //}, {@code !}, or {@code ;}) into deduplicated tokens.
     */
    public static List<String> parsePlainTextWordlist(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) return new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String[] lines = rawText.split("\\r?\\n");
        for (String line : lines) {
            if (line == null) continue;
            String s = line.trim();
            if (s.isEmpty()) continue;
            if (s.startsWith("#") || s.startsWith("//") || s.startsWith("!") || s.startsWith(";")) {
                continue;
            }
            if (s.length() > 160) continue;
            seen.add(s);
            if (seen.size() >= 600) break;
        }
        return new ArrayList<>(seen);
    }

    /**
     * Imports either a TeleVip JSON export or a plain-text wordlist (.txt) into {@link MessageFilterConfig}.
     */
    public static ImportResult importFromTextOrJson(String rawText, String optionalLabel) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        String trimmed = rawText.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            ImportResult jsonRes = MessageFilterConfig.importFromJson(trimmed);
            if (jsonRes.totalAdded() > 0) return jsonRes;
        }
        List<String> tokens = parsePlainTextWordlist(trimmed);
        if (tokens.isEmpty()) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        State state = MessageFilterConfig.getMutableCopy();
        Set<String> existingKeys = new LinkedHashSet<>();
        for (FilterRule r : state.rules) {
            if (r != null) existingKeys.add(r.dedupKey());
        }
        int addedRules = 0;
        for (int i = 0; i < tokens.size(); i += TOKENS_PER_BATCH_RULE) {
            int end = Math.min(tokens.size(), i + TOKENS_PER_BATCH_RULE);
            StringBuilder pat = new StringBuilder();
            for (int j = i; j < end; j++) {
                if (pat.length() > 0) pat.append(", ");
                pat.append(tokens.get(j));
            }
            FilterRule rule = new FilterRule(pat.toString());
            if (optionalLabel != null && !optionalLabel.trim().isEmpty()) {
                int batchNum = (i / TOKENS_PER_BATCH_RULE) + 1;
                rule.label = tokens.size() > TOKENS_PER_BATCH_RULE
                        ? (optionalLabel.trim() + " #" + batchNum)
                        : optionalLabel.trim();
            }
            rule.ensureDefaults();
            if (state.rules.size() < MessageFilterConfig.MAX_RULES && existingKeys.add(rule.dedupKey())) {
                state.rules.add(rule);
                addedRules++;
            }
        }
        if (addedRules > 0) {
            MessageFilterConfig.saveState(state);
        }
        return new ImportResult(addedRules, 0, 0, 0, 0);
    }

    /** Downloads a remote filter list URL (.txt or .json) on a background thread and merges it cleanly. */
    public static void fetchAndImportUrl(String rawUrl, Consumer<ImportResult> onComplete, Consumer<String> onError) {
        if (rawUrl == null || (!rawUrl.startsWith("https://") && !rawUrl.startsWith("http://"))) {
            if (onError != null) MainHandlerHolder.INSTANCE.post(() -> onError.accept("Invalid HTTP/HTTPS URL"));
            return;
        }
        IO_EXEC.execute(() -> {
            try {
                Request req = new Request.Builder()
                        .url(rawUrl.trim())
                        .header("User-Agent", "TeleVip-Next/" + BuildConfig.VERSION_NAME)
                        .build();
                try (Response resp = HTTP.newCall(req).execute()) {
                    if (!resp.isSuccessful()) {
                        throw new IOException("HTTP " + resp.code());
                    }
                    ResponseBody body = resp.body();
                    if (body == null) throw new IOException("Empty response");
                    byte[] bytes = body.bytes();
                    if (bytes.length > MAX_REMOTE_BYTES) {
                        bytes = java.util.Arrays.copyOf(bytes, MAX_REMOTE_BYTES);
                    }
                    String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                    ImportResult res = importFromTextOrJson(text, "URL Sync");
                    if (onComplete != null) MainHandlerHolder.INSTANCE.post(() -> onComplete.accept(res));
                }
            } catch (Throwable t) {
                Logger.e(t);
                String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                if (onError != null) MainHandlerHolder.INSTANCE.post(() -> onError.accept(msg));
            }
        });
    }
}
