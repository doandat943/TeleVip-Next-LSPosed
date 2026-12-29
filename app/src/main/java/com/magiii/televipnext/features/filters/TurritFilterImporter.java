package com.magiii.televipnext.features.filters;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ImportResult;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ShadowBanEntry;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.LongFunction;

/**
 * Pure JVM importer for Turrit ({@code org.telegram.group}) message shield rules
 * ({@code turrit/shield}) and shadow-banned users ({@code user_config}).
 */
public final class TurritFilterImporter {

    public static final int MAX_LOCAL_FILE_BYTES = 4 * 1024 * 1024;

    private static final int DIALOG_FILTER_FLAG_CONTACTS = 1;
    private static final int DIALOG_FILTER_FLAG_NON_CONTACTS = 1 << 1;
    private static final int DIALOG_FILTER_FLAG_GROUPS = 1 << 2;
    private static final int DIALOG_FILTER_FLAG_CHANNELS = 1 << 3;

    private static final String ACCOUNT_DIR_PREFIX = "account";
    private static final String TURRIT_DIR_NAME = "turrit";
    private static final String SHIELD_FILE_NAME = "shield";
    private static final String USER_CONFIG_FILE_NAME = "user_config";

    private TurritFilterImporter() {}

    /**
     * Discovers local Turrit {@code turrit/shield} and {@code user_config} files under the host
     * app's {@code filesDir} in deterministic order: account 0 (root) first, then numeric
     * {@code account<N>} ({@code N > 0}) directories sorted ascending by account number.
     */
    public static List<File> discoverLocalTurritFiles(File filesDir) {
        if (filesDir == null || !filesDir.isDirectory()) {
            return Collections.emptyList();
        }
        List<File> found = new ArrayList<>();
        addAccountFiles(filesDir, found);

        File[] children = filesDir.listFiles();
        if (children != null && children.length > 0) {
            List<AccountDir> accountDirs = new ArrayList<>();
            for (File child : children) {
                if (child == null || !child.isDirectory()) continue;
                int index = parsePositiveAccountDirIndex(child.getName());
                if (index > 0) {
                    accountDirs.add(new AccountDir(index, child));
                }
            }
            accountDirs.sort(Comparator.comparingInt(a -> a.index));
            for (AccountDir acc : accountDirs) {
                addAccountFiles(acc.dir, found);
            }
        }
        return found;
    }

    public static boolean hasLocalTurritFiles(File filesDir) {
        return !discoverLocalTurritFiles(filesDir).isEmpty();
    }

    /**
     * Encodes a Turrit literal substring keyword so that it contains zero TeleVip Next tokenizer
     * delimiters ({@code |,，;；\r\n}) and escapes glob wildcards ({@code *}, {@code ?}) and
     * backslashes ({@code \}), keeping normal literal keywords untouched while preserving exact
     * single-token literal matching in {@link MessageFilterConfig#parseKeywordTokens} and
     * {@link MessageFilterEngine}.
     */
    public static String encodeLiteralKeywordForTeleVip(String keyword) {
        if (keyword == null || keyword.isEmpty()) return "";
        if (!needsEncoding(keyword)) {
            return keyword;
        }
        StringBuilder sb = new StringBuilder(keyword.length() + 8);
        for (int i = 0; i < keyword.length(); i++) {
            char c = keyword.charAt(i);
            switch (c) {
                case '\\':
                    sb.append("\\\\");
                    break;
                case '|':
                    sb.append("\\x7c");
                    break;
                case ',':
                    sb.append("\\x2c");
                    break;
                case '\uFF0C':
                    sb.append("\\uff0c");
                    break;
                case ';':
                    sb.append("\\x3b");
                    break;
                case '\uFF1B':
                    sb.append("\\uff1b");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '*':
                    sb.append("\\*");
                    break;
                case '?':
                    sb.append("\\?");
                    break;
                default:
                    sb.append(c);
                    break;
            }
        }
        return sb.toString();
    }

    /**
     * Fast check whether {@code rawText} is a Turrit {@code RulesResult} ({@code upgradeList}) or
     * {@code UserConfig} ({@code bannedInfo}) JSON payload.
     */
    public static boolean isTurritJson(String rawText) {
        JsonObject obj = parseJsonObject(rawText);
        return obj != null && hasTurritPayload(obj);
    }

    /**
     * Imports Turrit shield rules and/or shadow-banned users from a raw JSON string into
     * {@code targetState} with deduplication. Does not modify {@code targetState.whitelistedChats}
     * or {@code targetState.enabled}.
     */
    public static ImportResult importFromJson(
            String rawJson, State targetState, LongFunction<String> titleResolver) {
        if (targetState == null || rawJson == null) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        String trimmed = stripBomAndTrim(rawJson);
        if (trimmed.isEmpty()) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        JsonObject root = parseJsonObject(trimmed);
        if (root == null || !hasTurritPayload(root)) {
            return new ImportResult(0, 0, 0, 0, 1);
        }
        return importFromJsonObject(root, targetState, titleResolver);
    }

    /**
     * Reads all discovered local Turrit files under {@code filesDir} (UTF-8, size-capped at
     * {@link #MAX_LOCAL_FILE_BYTES} each) and merges their rules and shadow bans into
     * {@code targetState}.
     */
    public static ImportResult importFromLocalFiles(
            File filesDir, State targetState, LongFunction<String> titleResolver) {
        if (filesDir == null || targetState == null) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        List<String> payloads = readLocalTurritPayloads(filesDir);
        return mergePayloadsIntoState(payloads, targetState, titleResolver);
    }

    /** Persists a Turrit JSON payload directly into {@link MessageFilterConfig} if anything was added. */
    public static ImportResult importIntoConfigFromJson(
            String rawJson, LongFunction<String> titleResolver) {
        final ImportResult[] resHolder = {new ImportResult(0, 0, 0, 0, 0)};
        MessageFilterConfig.updateStateIfChanged(state -> {
            ImportResult res = importFromJson(rawJson, state, titleResolver);
            resHolder[0] = res;
            return res.totalAdded() > 0;
        });
        return resHolder[0];
    }

    /**
     * Reads all local Turrit files under {@code filesDir} outside the config lock, then merges
     * into {@link MessageFilterConfig} and persists only if new items were added.
     */
    public static ImportResult importIntoConfigFromLocalFiles(
            File filesDir, LongFunction<String> titleResolver) {
        List<String> payloads = readLocalTurritPayloads(filesDir);
        if (payloads.isEmpty()) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        final ImportResult[] resHolder = {new ImportResult(0, 0, 0, 0, 0)};
        MessageFilterConfig.updateStateIfChanged(state -> {
            ImportResult res = mergePayloadsIntoState(payloads, state, titleResolver);
            resHolder[0] = res;
            return res.totalAdded() > 0;
        });
        return resHolder[0];
    }

    // -------------------------------------------------------------------------
    // Internal parsing & merge logic
    // -------------------------------------------------------------------------

    private static List<String> readLocalTurritPayloads(File filesDir) {
        List<File> files = discoverLocalTurritFiles(filesDir);
        if (files.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> payloads = new ArrayList<>(files.size());
        for (File file : files) {
            String content = readUtf8FileCapped(file, MAX_LOCAL_FILE_BYTES);
            if (content != null && !content.trim().isEmpty()) {
                payloads.add(content);
            }
        }
        return payloads;
    }

    private static ImportResult mergePayloadsIntoState(
            List<String> payloads, State targetState, LongFunction<String> titleResolver) {
        if (payloads.isEmpty() || targetState == null) {
            return new ImportResult(0, 0, 0, 0, 0);
        }
        int rulesAdded = 0;
        int shadowBansAdded = 0;
        int duplicatesSkipped = 0;
        int invalidSkipped = 0;
        for (String payload : payloads) {
            JsonObject root = parseJsonObject(payload);
            if (root == null) {
                invalidSkipped++;
                continue;
            }
            if (!hasTurritPayload(root)) {
                continue;
            }
            ImportResult part = importFromJsonObject(root, targetState, titleResolver);
            rulesAdded += part.rulesAdded;
            shadowBansAdded += part.shadowBansAdded;
            duplicatesSkipped += part.duplicatesSkipped;
            invalidSkipped += part.invalidSkipped;
        }
        return new ImportResult(rulesAdded, shadowBansAdded, 0, duplicatesSkipped, invalidSkipped);
    }

    private static ImportResult importFromJsonObject(
            JsonObject root, State targetState, LongFunction<String> titleResolver) {
        if (targetState.rules == null) targetState.rules = new ArrayList<>();
        if (targetState.shadowBans == null) targetState.shadowBans = new ArrayList<>();

        int rulesAdded = 0;
        int shadowBansAdded = 0;
        int duplicatesSkipped = 0;
        int invalidSkipped = 0;

        if (root.has("upgradeList") && root.get("upgradeList").isJsonArray()) {
            List<FilterRule> candidates = new ArrayList<>();
            for (JsonElement el : root.getAsJsonArray("upgradeList")) {
                if (el == null || !el.isJsonObject()) {
                    invalidSkipped++;
                    continue;
                }
                FilterRule parsed = parseShieldPlan(el.getAsJsonObject(), titleResolver);
                if (parsed != null) {
                    candidates.add(parsed);
                }
            }
            ImportResult rulesRes = MessageFilterConfig.mergeRulesIntoState(targetState, candidates);
            rulesAdded += rulesRes.rulesAdded;
            duplicatesSkipped += rulesRes.duplicatesSkipped;
            invalidSkipped += rulesRes.invalidSkipped;
        }

        if (root.has("bannedInfo") && root.get("bannedInfo").isJsonObject()) {
            JsonObject bannedInfo = root.getAsJsonObject("bannedInfo");
            if (bannedInfo.has("bannedList") && bannedInfo.get("bannedList").isJsonArray()) {
                Set<Long> existingPeers = new LinkedHashSet<>();
                for (ShadowBanEntry b : targetState.shadowBans) {
                    if (b != null) {
                        long existingPid = MessageFilterConfig.normalizePeerId(b.peerId);
                        if (existingPid > 0L) existingPeers.add(existingPid);
                    }
                }
                for (JsonElement listEl : bannedInfo.getAsJsonArray("bannedList")) {
                    if (listEl == null || !listEl.isJsonObject()) continue;
                    JsonObject bucket = listEl.getAsJsonObject();
                    if (!bucket.has("bannedUnitList") || !bucket.get("bannedUnitList").isJsonArray()) {
                        continue;
                    }
                    for (JsonElement unitEl : bucket.getAsJsonArray("bannedUnitList")) {
                        if (targetState.shadowBans.size() >= MessageFilterConfig.MAX_SHADOW_BANS) {
                            break;
                        }
                        if (unitEl == null || !unitEl.isJsonObject()) {
                            invalidSkipped++;
                            continue;
                        }
                        JsonObject unit = unitEl.getAsJsonObject();
                        long rawId = getLong(unit, "id", 0L);
                        long pid = MessageFilterConfig.normalizePeerId(rawId);
                        if (pid <= 0L) {
                            invalidSkipped++;
                            continue;
                        }
                        if (!existingPeers.add(pid)) {
                            duplicatesSkipped++;
                            continue;
                        }
                        String name = getTrimmedString(unit, "name");
                        if (name == null) {
                            name = resolveTitleSafely(titleResolver, rawId);
                        }
                        targetState.shadowBans.add(new ShadowBanEntry(pid, null, name));
                        shadowBansAdded++;
                    }
                }
            }
        }

        return new ImportResult(rulesAdded, shadowBansAdded, 0, duplicatesSkipped, invalidSkipped);
    }

    private static FilterRule parseShieldPlan(JsonObject plan, LongFunction<String> titleResolver) {
        if (getBoolean(plan, "removed", false)) {
            return null;
        }
        if (!plan.has("maskwords") || !plan.get("maskwords").isJsonArray()) {
            return null;
        }
        JsonArray maskwords = plan.getAsJsonArray("maskwords");
        if (maskwords.size() == 0) {
            return null;
        }

        StringBuilder patternBuilder = new StringBuilder();
        Set<String> seenLower = new LinkedHashSet<>();
        for (JsonElement kwEl : maskwords) {
            if (kwEl == null || kwEl.isJsonNull() || !kwEl.isJsonPrimitive()) continue;
            String raw = kwEl.getAsString();
            if (raw == null) continue;
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) continue;
            String encoded = encodeLiteralKeywordForTeleVip(trimmed);
            if (encoded.isEmpty()) continue;
            if (seenLower.add(encoded.toLowerCase(Locale.US))) {
                if (patternBuilder.length() > 0) patternBuilder.append('|');
                patternBuilder.append(encoded);
            }
        }
        if (patternBuilder.length() == 0) {
            return null;
        }

        FilterRule rule = new FilterRule(patternBuilder.toString());
        Integer status = getNullableInt(plan, "status");
        rule.enabled = (status == null || status == 1);
        rule.caseSensitive = false;
        rule.typeMask = MessageFilterConfig.TYPE_MASK_ANY;
        rule.label = buildPlanLabel(plan);

        int scopeMask = MessageFilterConfig.SCOPE_NONE;
        if (plan.has("entityInfo") && plan.get("entityInfo").isJsonObject()) {
            JsonObject entityInfo = plan.getAsJsonObject("entityInfo");
            Integer dialogFlagObj = getNullableInt(entityInfo, "dialogFlag");
            int dialogFlag = dialogFlagObj != null ? dialogFlagObj : 0;
            if ((dialogFlag & DIALOG_FILTER_FLAG_CHANNELS) != 0) {
                scopeMask |= MessageFilterConfig.SCOPE_CHANNELS;
            }
            if ((dialogFlag & DIALOG_FILTER_FLAG_GROUPS) != 0) {
                scopeMask |= MessageFilterConfig.SCOPE_GROUPS;
            }
            if ((dialogFlag & (DIALOG_FILTER_FLAG_CONTACTS | DIALOG_FILTER_FLAG_NON_CONTACTS)) != 0) {
                scopeMask |= MessageFilterConfig.SCOPE_PRIVATE;
            }

            if (entityInfo.has("entityIds") && entityInfo.get("entityIds").isJsonArray()) {
                for (JsonElement idEl : entityInfo.getAsJsonArray("entityIds")) {
                    long dialogId = parseLongElement(idEl);
                    if (dialogId == 0L) continue;
                    String title = resolveTitleSafely(titleResolver, dialogId);
                    rule.addIncludedChat(dialogId, title);
                }
            }
        }

        if (scopeMask != MessageFilterConfig.SCOPE_NONE) {
            rule.chatScopeMask = scopeMask;
        } else if (!rule.includedChats.isEmpty()) {
            rule.chatScopeMask = MessageFilterConfig.SCOPE_NONE;
        } else {
            rule.chatScopeMask = MessageFilterConfig.SCOPE_DEFAULT;
        }

        rule.ensureDefaults();
        return rule.isStructurallyValid() ? rule : null;
    }

    private static String buildPlanLabel(JsonObject plan) {
        Integer recommend = getNullableInt(plan, "recommend");
        if (recommend != null && recommend != 0) {
            return "Turrit Preset";
        }
        String idx = getIdString(plan, "idx");
        if (idx != null) {
            return "Turrit #" + idx;
        }
        String ruleId = getIdString(plan, "ruleId");
        if (ruleId != null) {
            return "Turrit #" + ruleId;
        }
        return "Turrit";
    }

    private static boolean needsEncoding(String keyword) {
        for (int i = 0; i < keyword.length(); i++) {
            char c = keyword.charAt(i);
            if (c == '\\' || c == '|' || c == ',' || c == '\uFF0C'
                    || c == ';' || c == '\uFF1B' || c == '\r' || c == '\n'
                    || c == '*' || c == '?') {
                return true;
            }
        }
        return false;
    }

    private static boolean hasTurritPayload(JsonObject obj) {
        return (obj.has("upgradeList") && obj.get("upgradeList").isJsonArray())
                || (obj.has("bannedInfo") && obj.get("bannedInfo").isJsonObject());
    }

    private static JsonObject parseJsonObject(String raw) {
        if (raw == null) return null;
        String trimmed = stripBomAndTrim(raw);
        if (!trimmed.startsWith("{")) return null;
        try {
            JsonElement root = JsonParser.parseString(trimmed);
            return root != null && root.isJsonObject() ? root.getAsJsonObject() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String stripBomAndTrim(String raw) {
        String trimmed = raw.trim();
        if (trimmed.startsWith("\uFEFF")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed;
    }

    private static void addAccountFiles(File accountDir, List<File> out) {
        File shield = new File(new File(accountDir, TURRIT_DIR_NAME), SHIELD_FILE_NAME);
        if (shield.isFile()) {
            out.add(shield);
        }
        File userConfig = new File(accountDir, USER_CONFIG_FILE_NAME);
        if (userConfig.isFile()) {
            out.add(userConfig);
        }
    }

    private static int parsePositiveAccountDirIndex(String dirName) {
        if (dirName == null || !dirName.startsWith(ACCOUNT_DIR_PREFIX)) return -1;
        String suffix = dirName.substring(ACCOUNT_DIR_PREFIX.length());
        if (suffix.isEmpty() || suffix.charAt(0) == '0') return -1;
        for (int i = 0; i < suffix.length(); i++) {
            char c = suffix.charAt(i);
            if (c < '0' || c > '9') return -1;
        }
        try {
            int val = Integer.parseInt(suffix);
            return val > 0 ? val : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static String readUtf8FileCapped(File file, int maxBytes) {
        if (file == null || !file.isFile()) return null;
        long len = file.length();
        if (len <= 0L || len > maxBytes) return null;
        try (InputStream in = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream((int) Math.min(len, 16_384))) {
            byte[] buf = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(buf)) != -1) {
                total += read;
                if (total > maxBytes) {
                    return null;
                }
                bos.write(buf, 0, read);
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return null;
        }
    }

    private static String resolveTitleSafely(LongFunction<String> resolver, long dialogId) {
        if (resolver == null || dialogId == 0L) return null;
        try {
            String title = resolver.apply(dialogId);
            return title != null && !title.trim().isEmpty() ? title.trim() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String getTrimmedString(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        String s = obj.get(key).getAsString();
        return s != null && !s.trim().isEmpty() ? s.trim() : null;
    }

    private static String getIdString(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive prim = obj.get(key).getAsJsonPrimitive();
        if (prim.isNumber()) {
            try {
                return Long.toString(prim.getAsLong());
            } catch (Throwable ignored) {
                return null;
            }
        }
        if (prim.isString()) {
            String s = prim.getAsString();
            return s != null && !s.trim().isEmpty() ? s.trim() : null;
        }
        return null;
    }

    private static Integer getNullableInt(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive prim = obj.get(key).getAsJsonPrimitive();
        if (!prim.isNumber()) return null;
        try {
            return prim.getAsInt();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long getLong(JsonObject obj, String key, long def) {
        if (!obj.has(key)) return def;
        long val = parseLongElement(obj.get(key));
        return val != 0L ? val : def;
    }

    private static long parseLongElement(JsonElement el) {
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) return 0L;
        JsonPrimitive prim = el.getAsJsonPrimitive();
        try {
            if (prim.isNumber()) {
                return prim.getAsLong();
            }
            if (prim.isString()) {
                String s = prim.getAsString().trim();
                return s.isEmpty() ? 0L : Long.parseLong(s);
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean def) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return def;
        }
        JsonPrimitive prim = obj.get(key).getAsJsonPrimitive();
        if (!prim.isBoolean()) return def;
        try {
            return prim.getAsBoolean();
        } catch (Throwable ignored) {
            return def;
        }
    }

    private static final class AccountDir {
        final int index;
        final File dir;

        AccountDir(int index, File dir) {
            this.index = index;
            this.dir = dir;
        }
    }
}
