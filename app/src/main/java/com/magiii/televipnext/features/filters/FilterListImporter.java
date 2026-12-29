package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.BuildConfig;

import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ImportResult;
import com.magiii.televipnext.core.logging.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.MainThread;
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
     * Imports TeleVip Next JSON, Turrit shield/user_config JSON, or a plain-text wordlist (.txt)
     * into {@link MessageFilterConfig}.
     */
    public static ImportResult importFromTextOrJson(String rawText, String optionalLabel) {
        if (rawText == null || rawText.trim().isEmpty()) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        String trimmed = rawText.trim();
        if (trimmed.startsWith("\uFEFF")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            if (TurritFilterImporter.isTurritJson(trimmed)) {
                return TurritFilterImporter.importIntoConfigFromJson(
                        trimmed, MessageSnapshotExtractor::resolveLocalPeerTitle);
            }
            ImportResult jsonRes = MessageFilterConfig.importFromJson(trimmed);
            if (jsonRes.totalAdded() > 0 || jsonRes.duplicatesSkipped > 0
                    || MessageFilterConfig.isTeleVipFilterJson(trimmed)) {
                return jsonRes;
            }
        }
        List<String> tokens = parsePlainTextWordlist(trimmed);
        if (tokens.isEmpty()) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        List<FilterRule> candidateRules = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i += TOKENS_PER_BATCH_RULE) {
            int end = Math.min(tokens.size(), i + TOKENS_PER_BATCH_RULE);
            String pat = MessageFilterConfig.joinKeywordTokens(tokens.subList(i, end));
            if (pat.isEmpty()) continue;
            FilterRule rule = new FilterRule(pat);
            if (optionalLabel != null && !optionalLabel.trim().isEmpty()) {
                int batchNum = (i / TOKENS_PER_BATCH_RULE) + 1;
                rule.label = tokens.size() > TOKENS_PER_BATCH_RULE
                        ? (optionalLabel.trim() + " #" + batchNum)
                        : optionalLabel.trim();
            }
            rule.ensureDefaults();
            candidateRules.add(rule);
        }
        int addedRules = MessageFilterConfig.addImportedRules(candidateRules);
        return new ImportResult(addedRules, 0, 0, 0, 0);
    }

    /** Runs a filter import I/O task on the shared single-threaded daemon executor. */
    public static void runBackground(Runnable task) {
        if (task == null) return;
        IO_EXEC.execute(task);
    }

    /** Downloads a remote filter list URL (.txt or .json) on a background thread and merges it cleanly. */
    public static void fetchAndImportUrl(String rawUrl, Consumer<ImportResult> onComplete, Consumer<String> onError) {
        if (rawUrl == null || (!rawUrl.startsWith("https://") && !rawUrl.startsWith("http://"))) {
            if (onError != null) MainThread.post(() -> onError.accept(Translator.get(Keys.FilterImportInvalidUrl)));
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
                    if (body == null) throw new IOException(Translator.get(Keys.FilterImportEmptyResponse));
                    byte[] bytes;
                    try (InputStream in = body.byteStream();
                         ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                        byte[] buf = new byte[8192];
                        int remaining = MAX_REMOTE_BYTES;
                        int read;
                        while (remaining > 0 && (read = in.read(buf, 0, Math.min(buf.length, remaining))) != -1) {
                            bos.write(buf, 0, read);
                            remaining -= read;
                        }
                        bytes = bos.toByteArray();
                    }
                    String text = new String(bytes, StandardCharsets.UTF_8);
                    ImportResult res = importFromTextOrJson(text, "URL Sync");
                    if (onComplete != null) MainThread.post(() -> onComplete.accept(res));
                }
            } catch (Throwable t) {
                Logger.e(t);
                String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
                if (onError != null) MainThread.post(() -> onError.accept(msg));
            }
        });
    }
}
