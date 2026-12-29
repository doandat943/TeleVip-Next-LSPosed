package com.magiii.televipnext.features.filters;

import com.magiii.televipnext.features.filters.MessageFilterConfig.FilterRule;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java O(n) keyword &amp; metadata matching engine for TeleVip Next Message Filters.
 * Evaluates whitelist rules, blocked users, shadow-banned peers, per-chat rules,
 * global shared rules, and message-type masks, caching results by
 * {@code (configVersion, dialogId, msgId, contentHash)}.
 */
public final class MessageFilterEngine {

    private static final int MAX_CACHE_ENTRIES = 1024;
    private static final int MAX_COUNTED_HITS = 4096;

    private static final Pattern URL_TOKEN_PATTERN =
            Pattern.compile("(?i)(?:https?://)?([a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:/[^\\s<>\"'\\)\\]]*)?)");
    private static final Pattern MENTION_OR_TAG_PATTERN =
            Pattern.compile("([@#][A-Za-z0-9_\\p{L}]{2,40})");

    public enum MatchKind {
        NONE,
        BLOCKED_USER,
        SHADOW_BAN,
        CHAT_RULE,
        GLOBAL_RULE
    }

    public static final class MatchResult {
        public static final MatchResult NOT_MATCHED = new MatchResult(MatchKind.NONE, null, null, 0L);

        public final MatchKind kind;
        public final String ruleId;
        public final String reason;
        public final long elapsedMicros;

        public MatchResult(MatchKind kind, String ruleId, String reason, long elapsedMicros) {
            this.kind = kind;
            this.ruleId = ruleId;
            this.reason = reason;
            this.elapsedMicros = elapsedMicros;
        }

        public boolean isMatched() {
            return kind != MatchKind.NONE;
        }
    }

    public static final class MessageSnapshot {
        public long dialogId;
        public int messageId;
        public long senderId;
        public long forwardPeerId;
        public boolean outgoing;
        public boolean privateChat;
        public boolean broadcastChannel;
        public boolean blockedSender;
        public boolean hasMedia;
        public boolean stickerOrGif;
        public boolean hasInlineButtons;
        public boolean forwarded;
        public boolean fromBot;

        public String text = "";
        public String caption = "";
        public String webpageText = "";
        public String urls = "";
        public String buttonTexts = "";
        public String senderName = "";
        public String forwardSourceName = "";

        public int contentHash() {
            int h = 17;
            h = 31 * h + Long.hashCode(dialogId);
            h = 31 * h + messageId;
            h = 31 * h + Long.hashCode(senderId);
            h = 31 * h + Long.hashCode(forwardPeerId);
            int flags = (outgoing ? 1 : 0)
                    | (privateChat ? 2 : 0)
                    | (broadcastChannel ? 4 : 0)
                    | (blockedSender ? 8 : 0)
                    | (hasMedia ? 16 : 0)
                    | (hasInlineButtons ? 32 : 0)
                    | (forwarded ? 64 : 0)
                    | (stickerOrGif ? 128 : 0)
                    | (fromBot ? 256 : 0);
            h = 31 * h + flags;
            h = 31 * h + (text != null ? text.hashCode() : 0);
            h = 31 * h + (caption != null ? caption.hashCode() : 0);
            h = 31 * h + (webpageText != null ? webpageText.hashCode() : 0);
            h = 31 * h + (urls != null ? urls.hashCode() : 0);
            h = 31 * h + (buttonTexts != null ? buttonTexts.hashCode() : 0);
            h = 31 * h + (senderName != null ? senderName.hashCode() : 0);
            h = 31 * h + (forwardSourceName != null ? forwardSourceName.hashCode() : 0);
            return h;
        }

        public int getChatScopeBit() {
            if (privateChat || dialogId > 0L) {
                return MessageFilterConfig.SCOPE_PRIVATE;
            }
            return broadcastChannel
                    ? MessageFilterConfig.SCOPE_CHANNELS
                    : MessageFilterConfig.SCOPE_GROUPS;
        }

        public String combinedPreviewText() {
            if (text != null && !text.trim().isEmpty()) return text.trim();
            if (caption != null && !caption.trim().isEmpty()) return caption.trim();
            if (webpageText != null && !webpageText.trim().isEmpty()) return webpageText.trim();
            if (buttonTexts != null && !buttonTexts.trim().isEmpty()) return buttonTexts.trim();
            return "";
        }
    }

    private static final int MAX_HAYSTACK_CHARS = 32_768;

    private static final class CompiledTerm {
        final String literal;
        final String globPattern;
        final boolean[] globLiteralMask;

        CompiledTerm(String literal, String globPattern, boolean[] globLiteralMask) {
            this.literal = literal;
            this.globPattern = globPattern;
            this.globLiteralMask = globLiteralMask;
        }
    }

    private static final class CompiledRule {
        final FilterRule rule;
        final List<CompiledTerm> blockTerms;
        final List<CompiledTerm> whitelistTerms;
        final int effectiveTypeMask;
        final int effectiveChatScopeMask;
        final boolean pureWhitelist;

        CompiledRule(
                FilterRule rule,
                List<CompiledTerm> blockTerms,
                List<CompiledTerm> whitelistTerms,
                int effectiveTypeMask,
                int effectiveChatScopeMask,
                boolean pureWhitelist) {
            this.rule = rule;
            this.blockTerms = blockTerms;
            this.whitelistTerms = whitelistTerms;
            this.effectiveTypeMask = effectiveTypeMask;
            this.effectiveChatScopeMask = effectiveChatScopeMask;
            this.pureWhitelist = pureWhitelist;
        }
    }

    private static final class CompiledState {
        final int version;
        final State state;
        final List<CompiledRule> globalWhitelist = new ArrayList<>();
        final List<CompiledRule> globalBlock = new ArrayList<>();
        final Map<Long, List<CompiledRule>> chatWhitelist = new LinkedHashMap<>();
        final Map<Long, List<CompiledRule>> chatBlock = new LinkedHashMap<>();
        final Set<Long> shadowBanIds = new LinkedHashSet<>();

        CompiledState(int version, State state) {
            this.version = version;
            this.state = state;
            if (state.shadowBans != null) {
                for (MessageFilterConfig.ShadowBanEntry b : state.shadowBans) {
                    if (b != null && b.peerId > 0L) {
                        shadowBanIds.add(MessageFilterConfig.normalizePeerId(b.peerId));
                    }
                }
            }
            if (state.rules != null) {
                for (FilterRule r : state.rules) {
                    if (r == null || !r.enabled) continue;
                    CompiledRule cr = compileRule(r);
                    if (cr == null) continue;
                    for (MessageFilterConfig.ChatRef chat : r.getIncludedChats()) {
                        Map<Long, List<CompiledRule>> targetMap = cr.pureWhitelist ? chatWhitelist : chatBlock;
                        targetMap.computeIfAbsent(chat.id, k -> new ArrayList<>()).add(cr);
                    }
                    if (cr.effectiveChatScopeMask != MessageFilterConfig.SCOPE_NONE) {
                        if (cr.pureWhitelist) globalWhitelist.add(cr);
                        else globalBlock.add(cr);
                    }
                }
            }
        }
    }

    private static volatile CompiledState cachedCompiled;
    private static final Map<String, MatchResult> MATCH_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, MatchResult>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, MatchResult> eldest) {
                    return size() > MAX_CACHE_ENTRIES;
                }
            });
    private static final Set<String> COUNTED_HITS = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final AtomicInteger SESSION_HIT_COUNT = new AtomicInteger(0);

    private MessageFilterEngine() {}

    public static int getSessionHitCount() {
        return SESSION_HIT_COUNT.get();
    }

    public static void clearRuntimeCache() {
        MATCH_CACHE.clear();
    }

    /**
     * Evaluates the live {@link MessageFilterConfig} against {@code snapshot} using the LRU cache.
     * Enforces all rules including direct-chat shadow bans (used for notifications, media
     * auto-download blocking, and Chat List preview masking).
     */
    public static MatchResult evaluateCached(MessageSnapshot snapshot) {
        return evaluateCachedInternal(snapshot, false);
    }

    /**
     * Evaluates the live {@link MessageFilterConfig} for an actively opened {@code ChatMessageCell}.
     * Bypasses direct self-shadow-ban when the user intentionally opens a shadow-banned 1-on-1 DM
     * or broadcast channel, while still filtering that peer in groups and forwarded messages, and
     * still enforcing independent keyword/type rules and forwards from other shadow-banned peers.
     */
    public static MatchResult evaluateCachedForChatView(MessageSnapshot snapshot) {
        return evaluateCachedInternal(snapshot, true);
    }

    private static MatchResult evaluateCachedInternal(
            MessageSnapshot snapshot, boolean bypassDirectSelfShadowBan) {
        if (snapshot == null) return MatchResult.NOT_MATCHED;
        CompiledState cs = getCompiledState();
        if (!cs.state.hasAnyActiveFilterWork()) {
            return MatchResult.NOT_MATCHED;
        }

        String cacheKey = (bypassDirectSelfShadowBan ? "V:" : "G:")
                + cs.version + ":" + snapshot.dialogId + ":" + snapshot.messageId + ":" + snapshot.contentHash();
        MatchResult cached = MATCH_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        MatchResult res = evaluateInternal(cs, snapshot, bypassDirectSelfShadowBan);
        MATCH_CACHE.put(cacheKey, res);
        if (res.isMatched() && snapshot.messageId > 0) {
            String hitKey = snapshot.dialogId + ":" + snapshot.messageId;
            if (COUNTED_HITS.size() < MAX_COUNTED_HITS && COUNTED_HITS.add(hitKey)) {
                SESSION_HIT_COUNT.incrementAndGet();
            }
        }
        return res;
    }

    /**
     * Pure deterministic evaluation against an explicit {@link State} (used by the Live Test Sandbox
     * and JVM unit tests). Does not mutate persistent state or hit counters.
     */
    public static MatchResult evaluate(State state, MessageSnapshot snapshot) {
        return evaluate(state, snapshot, false);
    }

    /**
     * Pure deterministic evaluation for an actively opened chat view (bypassing direct self
     * shadow-ban inside a shadow-banned 1-on-1 DM or broadcast channel).
     */
    public static MatchResult evaluateForChatView(State state, MessageSnapshot snapshot) {
        return evaluate(state, snapshot, true);
    }

    private static MatchResult evaluate(
            State state, MessageSnapshot snapshot, boolean bypassDirectSelfShadowBan) {
        if (state == null || snapshot == null || !state.hasAnyActiveFilterWork()) {
            return MatchResult.NOT_MATCHED;
        }
        CompiledState cs = new CompiledState(0, state);
        return evaluateInternal(cs, snapshot, bypassDirectSelfShadowBan);
    }

    /**
     * Reusable pre-compiled rule evaluator for loops (global search pruning, Live Test Sandbox).
     * Shares {@link #getCompiledState()} when evaluating the live global state.
     */
    public static final class CompiledEvaluator {
        private final CompiledState compiled;

        CompiledEvaluator(CompiledState compiled) {
            this.compiled = compiled;
        }

        public MatchResult evaluate(MessageSnapshot snapshot) {
            return evaluate(snapshot, false);
        }

        public MatchResult evaluate(MessageSnapshot snapshot, boolean bypassDirectSelfShadowBan) {
            if (compiled == null || snapshot == null || !compiled.state.hasAnyActiveFilterWork()) {
                return MatchResult.NOT_MATCHED;
            }
            return evaluateInternal(compiled, snapshot, bypassDirectSelfShadowBan);
        }
    }

    public static CompiledEvaluator compile(State state) {
        if (state == null || !state.hasAnyActiveFilterWork()) {
            return new CompiledEvaluator(null);
        }
        if (state == MessageFilterConfig.getState()) {
            return new CompiledEvaluator(getCompiledState());
        }
        return new CompiledEvaluator(new CompiledState(0, state));
    }

    /**
     * Returns {@code true} when {@code snap} is inside a direct 1-on-1 DM or broadcast channel
     * whose own peer is shadow-banned (no other participants share this feed).
     */
    public static boolean isDirectSelfShadowBanChat(State st, MessageSnapshot snap) {
        if (st == null || snap == null) return false;
        boolean isSelfPeerChat = snap.broadcastChannel || snap.privateChat || snap.dialogId > 0L;
        if (!isSelfPeerChat) return false;
        long dialogPid = MessageFilterConfig.normalizePeerId(snap.dialogId);
        return dialogPid > 0L && st.isShadowBanned(dialogPid);
    }

    /**
     * Extracts URL substrings from raw sample text (used by the Live Test Sandbox so plain text
     * without URLs does not falsely trigger {@code Has Link}).
     */
    public static String extractUrlsFromText(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        Matcher m = URL_TOKEN_PATTERN.matcher(raw);
        while (m.find()) {
            String u = m.group();
            if (u == null || u.isEmpty()) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(u);
        }
        return sb.toString();
    }

    /**
     * Extracts clickable keyword/domain/mention/hashtag/button suggestions from a message
     * for the in-chat Quick Filter bottom sheet.
     */
    public static List<String> extractSuggestedTokens(MessageSnapshot snapshot) {
        if (snapshot == null) return Collections.emptyList();
        Set<String> out = new LinkedHashSet<>();

        // 1. Mentions (@channel) & hashtags (#ad)
        String fullText = joinNonEmpty(" ", snapshot.text, snapshot.caption, snapshot.webpageText);
        if (!fullText.isEmpty()) {
            Matcher m = MENTION_OR_TAG_PATTERN.matcher(fullText);
            while (m.find() && out.size() < 4) {
                out.add(m.group(1));
            }
        }

        // 2. Domains from URLs
        String allUrls = joinNonEmpty(" ", snapshot.urls, fullText);
        if (!allUrls.isEmpty()) {
            Matcher um = URL_TOKEN_PATTERN.matcher(allUrls);
            while (um.find() && out.size() < 7) {
                String match = um.group(1);
                if (match == null) continue;
                int slash = match.indexOf('/');
                String host = slash > 0 ? match.substring(0, slash) : match;
                if (host.startsWith("www.")) host = host.substring(4);
                if (host.length() >= 4 && host.contains(".")) {
                    out.add(host.toLowerCase(Locale.US));
                }
            }
        }

        // 3. Inline button texts
        if (snapshot.buttonTexts != null && !snapshot.buttonTexts.trim().isEmpty()) {
            for (String line : snapshot.buttonTexts.split("\\r?\\n")) {
                String t = line.trim();
                if (t.length() >= 2 && t.length() <= 32) {
                    out.add(t);
                    if (out.size() >= 9) break;
                }
            }
        }

        // 4. Forward source name
        if (snapshot.forwardSourceName != null && snapshot.forwardSourceName.trim().length() >= 2) {
            out.add(snapshot.forwardSourceName.trim());
        }

        // 5. Notable words / CJK phrases from message text if still few chips
        if (out.size() < 8 && !fullText.isEmpty()) {
            for (String word : fullText.split("[\\s,.;:!?()\\[\\]\"'<>，。、；：！？（）【】《》「」『』“”‘’…—·]+")) {
                String w = word.trim();
                if (w.isEmpty() || w.startsWith("http")) continue;
                if (containsCjk(w)) {
                    if (w.length() >= 2 && w.length() <= 24) {
                        out.add(w);
                    } else if (w.length() > 24) {
                        int addedChunks = 0;
                        int pos = 0;
                        while (pos < w.length() && addedChunks < 2 && out.size() < 10) {
                            int end = Math.min(w.length(), pos + 12);
                            if (end < w.length() && Character.isHighSurrogate(w.charAt(end - 1))) {
                                end--;
                            }
                            if (end <= pos) break;
                            String chunk = w.substring(pos, end);
                            if (chunk.length() >= 2) {
                                out.add(chunk);
                                addedChunks++;
                            }
                            pos = end;
                        }
                    }
                } else if (w.length() >= 4 && w.length() <= 24) {
                    out.add(w);
                }
                if (out.size() >= 10) break;
            }
        }

        return new ArrayList<>(out);
    }

    private static boolean containsCjk(String s) {
        if (s == null || s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= '\u4E00' && ch <= '\u9FFF')
                    || (ch >= '\u3400' && ch <= '\u4DBF')
                    || (ch >= '\u3040' && ch <= '\u30FF')
                    || (ch >= '\uAC00' && ch <= '\uD7AF')) {
                return true;
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Core evaluation pipeline
    // -------------------------------------------------------------------------

    private static CompiledState getCompiledState() {
        int ver = MessageFilterConfig.getVersion();
        CompiledState cs = cachedCompiled;
        if (cs != null && cs.version == ver) {
            return cs;
        }
        synchronized (MessageFilterEngine.class) {
            ver = MessageFilterConfig.getVersion();
            if (cachedCompiled == null || cachedCompiled.version != ver) {
                cachedCompiled = new CompiledState(ver, MessageFilterConfig.getState());
                MATCH_CACHE.clear();
            }
            return cachedCompiled;
        }
    }

    private static MatchResult evaluateInternal(
            CompiledState cs, MessageSnapshot snap, boolean bypassDirectSelfShadowBan) {
        long start = System.nanoTime();
        State st = cs.state;

        // 1. Never filter user's own outgoing messages if configured
        if (snap.outgoing && st.neverFilterOwnMessages) {
            return MatchResult.NOT_MATCHED;
        }

        long dialogKey = snap.dialogId;
        if (st.isChatWhitelisted(dialogKey)) {
            return MatchResult.NOT_MATCHED;
        }
        int snapScopeBit = snap.getChatScopeBit();

        // 2. Blocked users (Telegram native block list)
        if (st.hideBlockedUsers && snap.blockedSender) {
            return new MatchResult(MatchKind.BLOCKED_USER, null, "Blocked user",
                    Math.max(1L, (System.nanoTime() - start) / 1_000L));
        }

        // 3. Shadow Ban (sender peer OR forwarded peer)
        if (!cs.shadowBanIds.isEmpty()) {
            long dialogPid = MessageFilterConfig.normalizePeerId(snap.dialogId);
            boolean isDirectSelfChat = bypassDirectSelfShadowBan
                    && dialogPid > 0L
                    && (snap.broadcastChannel || snap.privateChat || snap.dialogId > 0L)
                    && cs.shadowBanIds.contains(dialogPid);
            long senderPid = MessageFilterConfig.normalizePeerId(snap.senderId);
            if (senderPid > 0L && cs.shadowBanIds.contains(senderPid)
                    && !(isDirectSelfChat && senderPid == dialogPid)) {
                String who = snap.senderName != null && !snap.senderName.isEmpty() ? snap.senderName : ("ID " + senderPid);
                return new MatchResult(MatchKind.SHADOW_BAN, null, who,
                        Math.max(1L, (System.nanoTime() - start) / 1_000L));
            }
            if (st.filterForwardSource && snap.forwardPeerId != 0L) {
                long fwdPid = MessageFilterConfig.normalizePeerId(snap.forwardPeerId);
                if (fwdPid > 0L && cs.shadowBanIds.contains(fwdPid)
                        && !(isDirectSelfChat && fwdPid == dialogPid)) {
                    String who = snap.forwardSourceName != null && !snap.forwardSourceName.isEmpty()
                            ? snap.forwardSourceName : ("ID " + fwdPid);
                    return new MatchResult(MatchKind.SHADOW_BAN, null, who,
                            Math.max(1L, (System.nanoTime() - start) / 1_000L));
                }
            }
        }

        HaystackCache hay = new HaystackCache(snap);

        // 4. Standalone whitelist-only rules exempt matching messages from keyword block rules
        List<CompiledRule> chatWhite = cs.chatWhitelist.get(dialogKey);
        if (chatWhite != null && matchesAny(chatWhite, hay, snap, dialogKey, snapScopeBit, false, st) != null) {
            return MatchResult.NOT_MATCHED;
        }
        if (!cs.globalWhitelist.isEmpty()) {
            if (matchesAny(cs.globalWhitelist, hay, snap, dialogKey, snapScopeBit, true, st) != null) {
                return MatchResult.NOT_MATCHED;
            }
        }

        // 5. Per-chat block rules (each rule also applies its own whitelist keywords)
        List<CompiledRule> chatRules = cs.chatBlock.get(dialogKey);
        if (chatRules != null) {
            CompiledRule hit = matchesAny(chatRules, hay, snap, dialogKey, snapScopeBit, false, st);
            if (hit != null) {
                return new MatchResult(MatchKind.CHAT_RULE, hit.rule.id, hit.rule.getDisplayLabel(),
                        Math.max(1L, (System.nanoTime() - start) / 1_000L));
            }
        }

        // 6. Global shared block rules (filtered by each rule's chatScopeMask: Channels / Groups / Private)
        if (!cs.globalBlock.isEmpty()) {
            CompiledRule hit = matchesAny(cs.globalBlock, hay, snap, dialogKey, snapScopeBit, true, st);
            if (hit != null) {
                return new MatchResult(MatchKind.GLOBAL_RULE, hit.rule.id, hit.rule.getDisplayLabel(),
                        Math.max(1L, (System.nanoTime() - start) / 1_000L));
            }
        }

        return MatchResult.NOT_MATCHED;
    }

    private static final class HaystackCache {
        final MessageSnapshot snap;
        private boolean built;
        private String raw;
        private String lower;

        HaystackCache(MessageSnapshot snap) {
            this.snap = snap;
        }

        String getRaw() {
            if (!built) {
                built = true;
                raw = buildHaystack(snap);
            }
            return raw;
        }

        String getLower() {
            if (lower == null) {
                String r = getRaw();
                lower = r.isEmpty() ? "" : r.toLowerCase(Locale.US);
            }
            return lower;
        }

        String get(boolean caseSensitive) {
            return caseSensitive ? getRaw() : getLower();
        }
    }

    private static CompiledRule matchesAny(
            List<CompiledRule> list,
            HaystackCache hay,
            MessageSnapshot snap,
            long dialogKey,
            int snapScopeBit,
            boolean isGlobalList,
            State st) {
        for (CompiledRule cr : list) {
            if (isGlobalList) {
                if ((cr.effectiveChatScopeMask & snapScopeBit) == 0) {
                    continue;
                }
                if (cr.rule.excludesChat(dialogKey)) {
                    continue;
                }
            }
            if (matchesRule(cr, hay, snap)) {
                return cr;
            }
        }
        return null;
    }

    private static boolean matchesRule(CompiledRule cr, HaystackCache hay, MessageSnapshot snap) {
        FilterRule r = cr.rule;

        // Pure whitelist-only rule (no block keywords & no message-type restriction)
        if (cr.pureWhitelist) {
            if (cr.whitelistTerms == null || cr.whitelistTerms.isEmpty()) return false;
            String norm = hay.get(r.caseSensitive);
            if (norm.isEmpty()) return false;
            return containsAnyTerm(norm, cr.whitelistTerms);
        }

        // 1. Optional multi-select message-type gate (0 = any message)
        if (!matchesTypeMask(cr.effectiveTypeMask, snap)) {
            return false;
        }

        // 2. Determine whether the rule's block condition matches
        String normHaystack = null;
        boolean matchedBlock;
        if (cr.blockTerms != null && !cr.blockTerms.isEmpty()) {
            normHaystack = hay.get(r.caseSensitive);
            if (normHaystack.isEmpty()) return false;
            matchedBlock = containsAnyTerm(normHaystack, cr.blockTerms);
        } else {
            // Type-only rule (empty block keywords + 1 or more selected message types)
            matchedBlock = cr.effectiveTypeMask != MessageFilterConfig.TYPE_MASK_ANY;
        }
        if (!matchedBlock) {
            return false;
        }

        // 3. Per-rule whitelist check: if message ALSO contains any whitelist keyword, DO NOT block!
        if (cr.whitelistTerms != null && !cr.whitelistTerms.isEmpty()) {
            if (normHaystack == null) {
                normHaystack = hay.get(r.caseSensitive);
            }
            if (!normHaystack.isEmpty() && containsAnyTerm(normHaystack, cr.whitelistTerms)) {
                return false;
            }
        }

        return true;
    }

    private static boolean containsAnyTerm(String normHaystack, List<CompiledTerm> terms) {
        String bounded = normHaystack.length() > MAX_HAYSTACK_CHARS
                ? normHaystack.substring(0, MAX_HAYSTACK_CHARS) : normHaystack;
        for (CompiledTerm term : terms) {
            if (term.globPattern != null) {
                if (matchesGlobSubstring(bounded, term.globPattern, term.globLiteralMask)) {
                    return true;
                }
            } else if (term.literal != null && !term.literal.isEmpty() && bounded.contains(term.literal)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Linear-time non-backtracking substring glob matcher supporting {@code *} (0+ any chars) and
     * {@code ?} (1 any char). Immune to ReDoS regardless of consecutive wildcards.
     */
    static boolean matchesGlobSubstring(String text, String pattern) {
        return matchesGlobSubstring(text, pattern, null);
    }

    private static boolean matchesGlobSubstring(String text, String pattern, boolean[] literalMask) {
        int n = text.length();
        int m = pattern.length();
        if (m == 0) return true;
        int ti = 0;
        int pi = 0;
        int starIdx = -1;
        int matchIdx = 0;
        while (pi < m) {
            char pc = pattern.charAt(pi);
            boolean isEscaped = literalMask != null && literalMask[pi];
            if (!isEscaped && pc == '*') {
                starIdx = pi;
                matchIdx = ti;
                pi++;
            } else if (ti < n && ((!isEscaped && pc == '?') || pc == text.charAt(ti))) {
                ti++;
                pi++;
            } else if (ti < n) {
                matchIdx++;
                ti = matchIdx;
                pi = starIdx + 1;
            } else {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesTypeMask(int typeMask, MessageSnapshot snap) {
        int m = typeMask & MessageFilterConfig.TYPE_MASK_ALL_KNOWN;
        if (m == MessageFilterConfig.TYPE_MASK_ANY) {
            return true;
        }
        if ((m & MessageFilterConfig.TYPE_BIT_LINK) != 0 && hasLink(snap)) return true;
        if ((m & MessageFilterConfig.TYPE_BIT_BUTTON) != 0 && hasButton(snap)) return true;
        if ((m & MessageFilterConfig.TYPE_BIT_MEDIA) != 0 && snap.hasMedia) return true;
        if ((m & MessageFilterConfig.TYPE_BIT_FORWARDED) != 0 && (snap.forwarded || snap.forwardPeerId != 0L)) return true;
        if ((m & MessageFilterConfig.TYPE_BIT_STICKER) != 0 && snap.stickerOrGif) return true;
        if ((m & MessageFilterConfig.TYPE_BIT_BOT) != 0 && snap.fromBot) return true;
        return false;
    }

    private static boolean hasLink(MessageSnapshot snap) {
        return (snap.urls != null && !snap.urls.trim().isEmpty())
                || (snap.webpageText != null && !snap.webpageText.trim().isEmpty())
                || URL_TOKEN_PATTERN.matcher(joinNonEmpty(" ", snap.text, snap.caption)).find();
    }

    private static boolean hasButton(MessageSnapshot snap) {
        return snap.hasInlineButtons || (snap.buttonTexts != null && !snap.buttonTexts.trim().isEmpty());
    }

    private static String buildHaystack(MessageSnapshot snap) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, snap.text);
        appendPart(sb, snap.caption);
        appendPart(sb, snap.webpageText);
        appendPart(sb, snap.urls);
        appendPart(sb, snap.buttonTexts);
        appendPart(sb, snap.forwardSourceName);
        appendPart(sb, snap.senderName);
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (part == null || part.isEmpty()) return;
        if (sb.length() > 0) sb.append('\n');
        sb.append(part);
    }

    private static String joinNonEmpty(String sep, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(sep);
            sb.append(p.trim());
        }
        return sb.toString();
    }

    private static CompiledRule compileRule(FilterRule rule) {
        if (rule == null || !rule.isStructurallyValid()) return null;
        int effTypeMask = rule.getEffectiveTypeMask();
        int effScopeMask = rule.getEffectiveChatScopeMask();
        String blkPat = rule.getEffectiveBlockPattern();
        String whtPat = rule.getEffectiveWhitelistPattern();
        List<CompiledTerm> whiteTerms = parseCompiledTerms(whtPat, rule.caseSensitive);
        boolean pureWhite = rule.isPureWhitelistRule();

        if (pureWhite) {
            if (whiteTerms.isEmpty()) return null;
            return new CompiledRule(rule, Collections.emptyList(), whiteTerms, effTypeMask, effScopeMask, true);
        }

        if (blkPat.isEmpty()) {
            if (effTypeMask == MessageFilterConfig.TYPE_MASK_ANY) return null;
            return new CompiledRule(rule, Collections.emptyList(), whiteTerms, effTypeMask, effScopeMask, false);
        }

        List<CompiledTerm> blockTerms = parseCompiledTerms(blkPat, rule.caseSensitive);
        if (blockTerms.isEmpty() && effTypeMask == MessageFilterConfig.TYPE_MASK_ANY) return null;
        return new CompiledRule(rule, blockTerms, whiteTerms, effTypeMask, effScopeMask, false);
    }

    private static List<CompiledTerm> parseCompiledTerms(String rawPattern, boolean caseSensitive) {
        if (rawPattern == null || rawPattern.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<CompiledTerm> terms = new ArrayList<>();
        for (String raw : rawPattern.split("[|\\r\\n]+")) {
            String t = raw.trim();
            if (t.isEmpty()) continue;
            CompiledTerm compiled = compileSingleTerm(t, caseSensitive);
            if (compiled != null) {
                terms.add(compiled);
            }
        }
        return terms;
    }

    private static CompiledTerm compileSingleTerm(String token, boolean caseSensitive) {
        int len = token.length();
        StringBuilder decoded = new StringBuilder(len);
        boolean[] escapedFlags = null;
        boolean hasUnescapedWildcard = false;
        boolean hasEscapedWildcard = false;

        for (int i = 0; i < len; i++) {
            char c = token.charAt(i);
            if (c == '\\' && i + 1 < len) {
                char next = token.charAt(i + 1);
                if (next == '\\' || next == '*' || next == '?') {
                    if (next == '*' || next == '?') {
                        hasEscapedWildcard = true;
                        if (escapedFlags == null) escapedFlags = new boolean[len];
                        escapedFlags[decoded.length()] = true;
                    }
                    decoded.append(next);
                    i++;
                    continue;
                }
                if (next == 'r') {
                    decoded.append('\r');
                    i++;
                    continue;
                }
                if (next == 'n') {
                    decoded.append('\n');
                    i++;
                    continue;
                }
                if (next == 'x' && i + 3 < len) {
                    int hex = parseHex(token, i + 2, 2);
                    if (hex >= 0) {
                        char ch = (char) hex;
                        if (ch == '*' || ch == '?') {
                            hasEscapedWildcard = true;
                            if (escapedFlags == null) escapedFlags = new boolean[len];
                            escapedFlags[decoded.length()] = true;
                        }
                        decoded.append(ch);
                        i += 3;
                        continue;
                    }
                }
                if (next == 'u' && i + 5 < len) {
                    int hex = parseHex(token, i + 2, 4);
                    if (hex >= 0) {
                        char ch = (char) hex;
                        if (ch == '*' || ch == '?') {
                            hasEscapedWildcard = true;
                            if (escapedFlags == null) escapedFlags = new boolean[len];
                            escapedFlags[decoded.length()] = true;
                        }
                        decoded.append(ch);
                        i += 5;
                        continue;
                    }
                }
            }
            if (c == '*' || c == '?') {
                hasUnescapedWildcard = true;
            }
            decoded.append(c);
        }

        if (decoded.length() == 0) return null;
        if (!hasUnescapedWildcard) {
            String literal = caseSensitive ? decoded.toString() : decoded.toString().toLowerCase(Locale.US);
            return new CompiledTerm(literal, null, null);
        }
        if (!hasEscapedWildcard) {
            String normalized = caseSensitive ? decoded.toString() : decoded.toString().toLowerCase(Locale.US);
            return new CompiledTerm(normalized, normalizeGlob(normalized), null);
        }
        return compileMixedGlob(decoded, escapedFlags, caseSensitive);
    }

    private static CompiledTerm compileMixedGlob(
            StringBuilder decoded, boolean[] escapedFlags, boolean caseSensitive) {
        int len = decoded.length();
        StringBuilder glob = new StringBuilder(len);
        boolean[] mask = new boolean[len * 2];
        int outLen = 0;
        for (int i = 0; i < len; i++) {
            char c = decoded.charAt(i);
            boolean esc = escapedFlags != null && i < escapedFlags.length && escapedFlags[i];
            if (!esc && c == '*') {
                if (outLen > 0 && glob.charAt(outLen - 1) == '*' && !mask[outLen - 1]) {
                    continue;
                }
                if (outLen >= mask.length) mask = java.util.Arrays.copyOf(mask, mask.length * 2);
                glob.append('*');
                mask[outLen++] = false;
            } else if (!esc && c == '?') {
                if (outLen >= mask.length) mask = java.util.Arrays.copyOf(mask, mask.length * 2);
                glob.append('?');
                mask[outLen++] = false;
            } else if (esc) {
                if (outLen >= mask.length) mask = java.util.Arrays.copyOf(mask, mask.length * 2);
                glob.append(c);
                mask[outLen++] = true;
            } else if (caseSensitive || c < 128) {
                if (outLen >= mask.length) mask = java.util.Arrays.copyOf(mask, mask.length * 2);
                glob.append(caseSensitive ? c : Character.toLowerCase(c));
                mask[outLen++] = false;
            } else {
                String lowered = String.valueOf(c).toLowerCase(Locale.US);
                for (int j = 0; j < lowered.length(); j++) {
                    if (outLen >= mask.length) mask = java.util.Arrays.copyOf(mask, mask.length * 2);
                    glob.append(lowered.charAt(j));
                    mask[outLen++] = false;
                }
            }
        }
        String pattern = glob.toString();
        return new CompiledTerm(pattern, pattern, java.util.Arrays.copyOf(mask, outLen));
    }

    private static int parseHex(String s, int start, int digits) {
        int val = 0;
        for (int i = 0; i < digits; i++) {
            int d = Character.digit(s.charAt(start + i), 16);
            if (d < 0) return -1;
            val = (val << 4) | d;
        }
        return val;
    }

    private static String normalizeGlob(String term) {
        StringBuilder sb = new StringBuilder(term.length());
        for (int i = 0; i < term.length(); i++) {
            char c = term.charAt(i);
            if (c == '*' && sb.length() > 0 && sb.charAt(sb.length() - 1) == '*') {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
