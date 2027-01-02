package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Clones {@code TL_iv$RichMessage} / {@code TL_iv$TL_inputRichMessage} trees into fresh
 * {@code TL_iv$RichMessage} instances without mutating Telegram's originals, extracts
 * translatable {@code TL_iv$textPlain} leaves in document order, and writes translated
 * strings back while preserving surrounding whitespace and rich formatting blocks.
 */
final class RichMessageTranslator {

    private static final String CANONICAL_TL_IV_PREFIX = "org.telegram.tgnet.tl.TL_iv$";
    private static final int FLAG_RTL = 1;
    private static final int FLAG_PART = 2;
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Field[]> NODE_FIELDS_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Boolean> R8_IV_CLASS_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static Field[] getClonableFields(Class<?> cls) {
        Field[] cached = NODE_FIELDS_CACHE.get(cls);
        if (cached != null) return cached;
        List<Class<?>> hierarchy = new ArrayList<>(4);
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            hierarchy.add(c);
        }
        Collections.reverse(hierarchy);
        List<Field> fields = new ArrayList<>();
        for (Class<?> c : hierarchy) {
            for (Field f : c.getDeclaredFields()) {
                int mods = f.getModifiers();
                if (Modifier.isStatic(mods) || Modifier.isFinal(mods)) continue;
                try {
                    f.setAccessible(true);
                    fields.add(f);
                } catch (Throwable ignored) {}
            }
        }
        Field[] arr = fields.toArray(new Field[0]);
        NODE_FIELDS_CACHE.put(cls, arr);
        return arr;
    }

    private static final Set<String> NON_TRANSLATABLE_NODE_NAMES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "pageBlockPreformatted",
                    "pageBlockMath",
                    "pageBlockAnchor",
                    "pageBlockEmbed",
                    "textMath",
                    "textFixed",
                    "textAutoUrl",
                    "textAutoEmail",
                    "textAutoPhone",
                    "textEmail",
                    "textPhone",
                    "textBankCard",
                    "textCashtag",
                    "textTonAddress",
                    "textHashtag",
                    "textMention",
                    "textMentionName",
                    "textBotCommand",
                    "textAnchor",
                    "textCustomEmoji",
                    "textDate",
                    "textImage",
                    "textEmpty"
            )));

    private RichMessageTranslator() {}

    /**
     * Lightweight read-only sampler returning up to {@code maxChars} of translatable
     * {@code textPlain} content from a {@code TL_iv$RichMessage} without cloning the tree.
     * Safe on the UI thread with bounded node traversal and cycle protection.
     */
    static String extractSampleText(Object richMessage, int maxChars) {
        return extractSampleText(richMessage, maxChars, CANONICAL_TL_IV_PREFIX);
    }

    static String extractSampleText(Object richMessage, int maxChars, String canonicalIvPrefix) {
        if (richMessage == null || maxChars <= 0) return "";
        Object rawBlocks = MappedReflect.getObject(richMessage, "blocks");
        if (!(rawBlocks instanceof List) || ((List<?>) rawBlocks).isEmpty()) {
            return "";
        }
        String safeCanonical = canonicalIvPrefix != null ? canonicalIvPrefix : CANONICAL_TL_IV_PREFIX;
        String clonablePrefix = extractClonablePrefix(richMessage.getClass());
        StringBuilder sb = new StringBuilder(Math.min(maxChars, 128));
        IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>();
        int[] budget = new int[]{64};
        for (Object block : (List<?>) rawBlocks) {
            if (sb.length() >= maxChars || budget[0] <= 0) break;
            collectSampleText(block, visited, clonablePrefix, safeCanonical, sb, maxChars, budget);
        }
        return sb.toString().trim();
    }

    private static void collectSampleText(
            Object node,
            IdentityHashMap<Object, Boolean> visited,
            String clonablePrefix,
            String canonicalIvPrefix,
            StringBuilder out,
            int maxChars,
            int[] budget) {
        if (node == null || out.length() >= maxChars || budget[0] <= 0) return;
        if (visited.put(node, Boolean.TRUE) != null) return;
        Class<?> cls = node.getClass();
        if (!isClonableIvClass(cls, clonablePrefix, canonicalIvPrefix)) return;
        if (isNonTranslatableNode(cls, clonablePrefix, canonicalIvPrefix)) return;
        budget[0]--;

        String simpleName = extractSimpleInnerName(cls, clonablePrefix, canonicalIvPrefix);
        boolean isTextPlain = "textPlain".equals(simpleName);

        for (Field f : getClonableFields(cls)) {
            if (out.length() >= maxChars || budget[0] <= 0) return;
            try {
                String fname = f.getName();
                if ("parentRichText".equals(fname)) continue;
                Object val = f.get(node);
                if (val == null) continue;
                if (isTextPlain && f.getType() == String.class && "text".equals(fname)) {
                    String s = ((String) val).trim();
                    if (!s.isEmpty()) {
                        if (out.length() > 0) out.append(' ');
                        int rem = maxChars - out.length();
                        out.append(s.length() <= rem ? s : s.substring(0, rem));
                    }
                } else if (val instanceof List) {
                    for (Object el : (List<?>) val) {
                        if (out.length() >= maxChars || budget[0] <= 0) return;
                        collectSampleText(el, visited, clonablePrefix, canonicalIvPrefix, out, maxChars, budget);
                    }
                } else if (isClonableIvClass(val.getClass(), clonablePrefix, canonicalIvPrefix)) {
                    collectSampleText(val, visited, clonablePrefix, canonicalIvPrefix, out, maxChars, budget);
                }
            } catch (Throwable ignored) {}
        }
    }

    static final class TextSlot {
        final Object clonedTextPlain;
        final Field textField;
        final String leadingWs;
        final String trailingWs;

        TextSlot(Object clonedTextPlain, Field textField, String leadingWs, String trailingWs) {
            this.clonedTextPlain = clonedTextPlain;
            this.textField = textField;
            this.leadingWs = leadingWs;
            this.trailingWs = trailingWs;
        }
    }

    static final class PreparedBatch {
        final List<Object> clonedRichMessages;
        final List<String> coreTexts;
        private final List<TextSlot> slots;

        PreparedBatch(List<Object> clonedRichMessages, List<String> coreTexts, List<TextSlot> slots) {
            this.clonedRichMessages = clonedRichMessages;
            this.coreTexts = coreTexts;
            this.slots = slots;
        }

        boolean hasTranslatableTexts() {
            return !coreTexts.isEmpty();
        }

        void applyTranslations(List<String> translatedTexts) {
            if (translatedTexts == null) return;
            int count = Math.min(slots.size(), translatedTexts.size());
            for (int i = 0; i < count; i++) {
                String translated = translatedTexts.get(i);
                if (translated == null) continue;
                TextSlot slot = slots.get(i);
                try {
                    slot.textField.set(slot.clonedTextPlain, slot.leadingWs + translated + slot.trailingWs);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }

        Object buildResponse(Class<?> translatedRichMessageCls) {
            if (translatedRichMessageCls == null) return null;
            try {
                Object respObj = allocateResponseInstance(translatedRichMessageCls);
                if (respObj == null) {
                    Logger.w("RichMessageTranslator: cannot allocate response cls="
                            + translatedRichMessageCls.getName());
                    return null;
                }
                Field resultField = ReflectHelper.findFieldIfExists(translatedRichMessageCls, "result");
                if (resultField == null) {
                    Logger.w("RichMessageTranslator: response missing result field cls="
                            + translatedRichMessageCls.getName());
                    return null;
                }
                resultField.setAccessible(true);
                resultField.set(respObj, new ArrayList<>(clonedRichMessages));
                return respObj;
            } catch (Throwable t) {
                Logger.e(t);
                return null;
            }
        }
    }

    /**
     * Deep-clones each source {@code TL_iv$RichMessage} or {@code TL_iv$TL_inputRichMessage}
     * into a brand-new instance of {@code richMessageCls} and collects translatable text slots.
     * Returns {@code null} if {@code richMessageCls} cannot be instantiated or any source is null.
     */
    static PreparedBatch prepare(List<?> sourceRichMessages, Class<?> richMessageCls) {
        return prepare(sourceRichMessages, richMessageCls, CANONICAL_TL_IV_PREFIX);
    }

    static PreparedBatch prepare(
            List<?> sourceRichMessages, Class<?> richMessageCls, String canonicalIvPrefix) {
        if (sourceRichMessages == null || sourceRichMessages.isEmpty() || richMessageCls == null) {
            Logger.w("RichMessageTranslator: prepare aborted empty/null input richCls="
                    + (richMessageCls != null ? richMessageCls.getName() : "null"));
            return null;
        }
        String safeCanonicalPrefix = canonicalIvPrefix != null ? canonicalIvPrefix : CANONICAL_TL_IV_PREFIX;
        String clonablePrefix = extractClonablePrefix(richMessageCls);
        List<Object> clonedList = new ArrayList<>(sourceRichMessages.size());
        List<String> coreTexts = new ArrayList<>();
        List<TextSlot> slots = new ArrayList<>();

        for (Object source : sourceRichMessages) {
            if (source == null) {
                Logger.w("RichMessageTranslator: prepare aborted null source element");
                return null;
            }
            Object cloned = cloneTopLevelRichMessage(
                    source, richMessageCls, clonablePrefix, safeCanonicalPrefix, coreTexts, slots);
            if (cloned == null) return null;
            clonedList.add(cloned);
        }
        if (coreTexts.isEmpty()) {
            Object first = sourceRichMessages.get(0);
            Object rawBlocks = MappedReflect.getObject(first, "blocks");
            int blockCount = rawBlocks instanceof List ? ((List<?>) rawBlocks).size() : -1;
            String firstBlockCls = (rawBlocks instanceof List && !((List<?>) rawBlocks).isEmpty()
                    && ((List<?>) rawBlocks).get(0) != null)
                    ? ((List<?>) rawBlocks).get(0).getClass().getName()
                    : "none";
            Logger.w("RichMessageTranslator: extracted 0 translatable texts src="
                    + first.getClass().getName()
                    + " richCls=" + richMessageCls.getName()
                    + " prefix=" + (clonablePrefix.isEmpty() ? "<r8>" : clonablePrefix)
                    + " blocks=" + blockCount
                    + " firstBlock=" + firstBlockCls);
        }
        return new PreparedBatch(clonedList, coreTexts, slots);
    }

    private static Object cloneTopLevelRichMessage(
            Object source,
            Class<?> richMessageCls,
            String clonablePrefix,
            String canonicalIvPrefix,
            List<String> coreTexts,
            List<TextSlot> slots) {
        if (ReflectHelper.findFieldIfExists(source.getClass(), "blocks") == null) {
            Logger.w("RichMessageTranslator: source missing blocks field src=" + source.getClass().getName());
            return null;
        }
        Object target = allocateResponseInstance(richMessageCls);
        if (target == null) {
            Logger.w("RichMessageTranslator: cannot instantiate richCls=" + richMessageCls.getName());
            return null;
        }

        boolean rtl = MappedReflect.getBoolean(source, "rtl", false);
        boolean isAlreadyRich = richMessageCls.isInstance(source);
        boolean part = isAlreadyRich && MappedReflect.getBoolean(source, "part", false);
        int flags = isAlreadyRich
                ? MappedReflect.getInt(source, "flags", (rtl ? FLAG_RTL : 0) | (part ? FLAG_PART : 0))
                : ((rtl ? FLAG_RTL : 0) | (part ? FLAG_PART : 0));

        setFieldIfExists(target, "flags", flags);
        setFieldIfExists(target, "rtl", rtl);
        setFieldIfExists(target, "part", part);

        setFieldIfExists(target, "photos", shallowCopyList(MappedReflect.getObject(source, "photos")));
        setFieldIfExists(target, "documents", shallowCopyList(MappedReflect.getObject(source, "documents")));

        Object rawBlocks = MappedReflect.getObject(source, "blocks");
        ArrayList<Object> clonedBlocks = new ArrayList<>();
        if (rawBlocks instanceof List) {
            IdentityHashMap<Object, Object> visited = new IdentityHashMap<>();
            for (Object block : (List<?>) rawBlocks) {
                clonedBlocks.add(cloneNode(
                        block, visited, clonablePrefix, canonicalIvPrefix, false, coreTexts, slots));
            }
        }
        setFieldIfExists(target, "blocks", clonedBlocks);
        return target;
    }

    private static Object cloneNode(
            Object node,
            IdentityHashMap<Object, Object> visited,
            String clonablePrefix,
            String canonicalIvPrefix,
            boolean skipTranslate,
            List<String> coreTexts,
            List<TextSlot> slots) {
        if (node == null) return null;
        if (visited.containsKey(node)) {
            return visited.get(node);
        }
        Class<?> cls = node.getClass();
        if (!isClonableIvClass(cls, clonablePrefix, canonicalIvPrefix)) {
            return node;
        }
        Object copy = newInstanceNoArg(cls);
        if (copy == null && cls.getDeclaredConstructors().length == 0) {
            // R8-inlined TL structs (e.g. PageCaption "b5c") have zero <init> methods.
            // Synthetic subclasses with parameterized constructors still stay untouched.
            copy = ReflectHelper.allocateInstance(cls);
        }
        if (copy == null) {
            // Non-TL synthetic subclass without no-arg constructor: keep original untouched & unmutated
            visited.put(node, node);
            return node;
        }
        visited.put(node, copy);

        String simpleName = extractSimpleInnerName(cls, clonablePrefix, canonicalIvPrefix);
        boolean childSkip = skipTranslate || isNonTranslatableNode(cls, clonablePrefix, canonicalIvPrefix);
        boolean isTextPlain = "textPlain".equals(simpleName);

        for (Field f : getClonableFields(cls)) {
            try {
                String fname = f.getName();
                if (f.getType() == int.class
                        && ("cachedWidth".equals(fname) || "cachedHeight".equals(fname))) {
                    f.setInt(copy, 0);
                    continue;
                }
                Object val = f.get(node);
                if (val == null) {
                    f.set(copy, null);
                } else if (isTextPlain && !childSkip
                        && f.getType() == String.class && "text".equals(fname)) {
                    String raw = (String) val;
                    f.set(copy, raw);
                    recordTranslatableSlot(copy, f, raw, coreTexts, slots);
                } else if (val instanceof List) {
                    List<?> srcList = (List<?>) val;
                    ArrayList<Object> clonedList = new ArrayList<>(srcList.size());
                    for (Object el : srcList) {
                        clonedList.add(cloneNode(
                                el, visited, clonablePrefix, canonicalIvPrefix, childSkip, coreTexts, slots));
                    }
                    f.set(copy, clonedList);
                } else if (isClonableIvClass(val.getClass(), clonablePrefix, canonicalIvPrefix)) {
                    boolean fieldSkip = "parentRichText".equals(fname) ? skipTranslate : childSkip;
                    f.set(copy, cloneNode(
                            val, visited, clonablePrefix, canonicalIvPrefix, fieldSkip, coreTexts, slots));
                } else {
                    f.set(copy, val);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        return copy;
    }

    private static void recordTranslatableSlot(
            Object clonedTextPlain,
            Field textField,
            String raw,
            List<String> coreTexts,
            List<TextSlot> slots) {
        if (raw == null || raw.isEmpty()) return;
        int len = raw.length();
        int start = 0;
        while (start < len && Character.isWhitespace(raw.charAt(start))) {
            start++;
        }
        if (start >= len) return;
        int end = len;
        while (end > start && Character.isWhitespace(raw.charAt(end - 1))) {
            end--;
        }
        String core = raw.substring(start, end);
        if (TranslatorEngine.shouldSkipTranslation(core)) {
            return;
        }
        String leadingWs = start > 0 ? raw.substring(0, start) : "";
        String trailingWs = end < len ? raw.substring(end) : "";
        coreTexts.add(core);
        slots.add(new TextSlot(clonedTextPlain, textField, leadingWs, trailingWs));
    }

    private static String extractClonablePrefix(Class<?> richMessageCls) {
        String name = richMessageCls.getName();
        int dollar = name.lastIndexOf('$');
        // R8-repackaged TL_iv$RichMessage classes (e.g. "t9c") lose the outer '$' prefix while
        // sibling TL_iv$PageBlock / TL_iv$RichText / TL_iv$textPlain classes retain it.
        return dollar >= 0 ? name.substring(0, dollar + 1) : "";
    }

    private static boolean isClonableIvClass(
            Class<?> cls, String clonablePrefix, String canonicalIvPrefix) {
        if (cls == null || cls.isPrimitive() || cls.isArray()) return false;
        String name = cls.getName();
        if (name.startsWith("java.") || name.startsWith("javax.")
                || name.startsWith("android.") || name.startsWith("androidx.")
                || name.startsWith("kotlin.")) {
            return false;
        }
        if (!clonablePrefix.isEmpty() && name.startsWith(clonablePrefix)) {
            return true;
        }
        if (!canonicalIvPrefix.isEmpty() && name.startsWith(canonicalIvPrefix)) {
            return true;
        }
        boolean useCache = CANONICAL_TL_IV_PREFIX.equals(canonicalIvPrefix);
        if (useCache) {
            Boolean cached = R8_IV_CLASS_CACHE.get(cls);
            if (cached != null) return cached;
        }
        boolean matched = extendsIvPrefix(cls, canonicalIvPrefix)
                || (clonablePrefix.isEmpty() && isR8IvContainerClass(cls, canonicalIvPrefix));
        if (useCache) {
            R8_IV_CLASS_CACHE.put(cls, matched);
        }
        return matched;
    }

    private static boolean extendsIvPrefix(Class<?> cls, String canonicalIvPrefix) {
        if (canonicalIvPrefix.isEmpty()) return false;
        for (Class<?> c = cls.getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
            if (c.getName().startsWith(canonicalIvPrefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Matches R8-renamed {@code TL_iv$*} helper structs (e.g. {@code PageCaption}, list items,
     * table cells) that directly hold {@code TL_iv$RichText} / {@code TL_iv$PageBlock} fields,
     * without cloning unrelated {@code TLRPC$Photo} / {@code TLRPC$Document} objects.
     */
    private static boolean isR8IvContainerClass(Class<?> cls, String canonicalIvPrefix) {
        if (canonicalIvPrefix.isEmpty() || cls.getName().indexOf('.') >= 0) {
            return false;
        }
        for (Field f : getClonableFields(cls)) {
            String tname = f.getType().getName();
            if (tname.startsWith(canonicalIvPrefix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isNonTranslatableNode(
            Class<?> cls, String clonablePrefix, String canonicalIvPrefix) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            if (NON_TRANSLATABLE_NODE_NAMES.contains(
                    extractSimpleInnerName(c, clonablePrefix, canonicalIvPrefix))) {
                return true;
            }
        }
        return false;
    }

    private static String extractSimpleInnerName(
            Class<?> cls, String clonablePrefix, String canonicalIvPrefix) {
        String name = cls.getName();
        if (!canonicalIvPrefix.isEmpty() && name.startsWith(canonicalIvPrefix)) {
            return name.substring(canonicalIvPrefix.length());
        }
        if (!clonablePrefix.isEmpty() && name.startsWith(clonablePrefix)) {
            return name.substring(clonablePrefix.length());
        }
        return cls.getSimpleName();
    }

    private static Object allocateResponseInstance(Class<?> cls) {
        Object inst = newInstanceNoArg(cls);
        if (inst != null) return inst;
        // R8-inlined TL responses (e.g. TL_messages_translatedRichMessage "b2d") lose their
        // no-arg <init>; fall back to Unsafe allocation just like TranslatorHooks does for c2d.
        return ReflectHelper.allocateInstance(cls);
    }

    private static Object newInstanceNoArg(Class<?> cls) {
        try {
            Constructor<?> ctor = cls.getDeclaredConstructor();
            ctor.setAccessible(true);
            return ctor.newInstance();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static ArrayList<Object> shallowCopyList(Object raw) {
        if (raw instanceof List) {
            return new ArrayList<>((List<?>) raw);
        }
        return new ArrayList<>();
    }

    private static void setFieldIfExists(Object obj, String fieldName, Object value) {
        if (obj == null || fieldName == null) return;
        try {
            Field f = ReflectHelper.findFieldIfExists(obj.getClass(), fieldName);
            if (f == null) return;
            f.setAccessible(true);
            f.set(obj, value);
        } catch (Throwable ignored) {
        }
    }
}
