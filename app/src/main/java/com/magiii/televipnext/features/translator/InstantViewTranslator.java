package com.magiii.televipnext.features.translator;

import com.magiii.televipnext.core.logging.Logger;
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
import java.util.concurrent.ConcurrentHashMap;

/**
 * Extracts and clones translatable {@code TL_iv$textPlain} leaves inside Instant View
 * {@code TLRPC$WebPage#cached_page} ({@code TL_iv$Page#blocks}) trees without mutating
 * non-translatable blocks (code, math, mentions, URLs, etc.). Works with both unobfuscated
 * and R8-obfuscated field names.
 */
final class InstantViewTranslator {

    static final class FieldNames {
        final String cachedPageField;
        final String blocksField;
        final String textPlainField;

        FieldNames(String cachedPageField, String blocksField, String textPlainField) {
            this.cachedPageField = cachedPageField != null && !cachedPageField.isEmpty() ? cachedPageField : "cached_page";
            this.blocksField = blocksField != null && !blocksField.isEmpty() ? blocksField : "blocks";
            this.textPlainField = textPlainField != null && !textPlainField.isEmpty() ? textPlainField : "text";
        }
    }

    static final class TextSlot {
        final Object textNode;
        final Field textField;
        final String leadingWs;
        final String trailingWs;

        TextSlot(Object textNode, Field textField, String leadingWs, String trailingWs) {
            this.textNode = textNode;
            this.textField = textField;
            this.leadingWs = leadingWs;
            this.trailingWs = trailingWs;
        }
    }

    static final class PreparedPage {
        final Object webPage;
        final Field cachedPageField;
        final Object clonedPage;
        final List<String> coreTexts;
        final List<TextSlot> slots;

        PreparedPage(
                Object webPage,
                Field cachedPageField,
                Object clonedPage,
                List<String> coreTexts,
                List<TextSlot> slots) {
            this.webPage = webPage;
            this.cachedPageField = cachedPageField;
            this.clonedPage = clonedPage;
            this.coreTexts = coreTexts;
            this.slots = slots;
        }

        boolean hasTranslatableTexts() {
            return !coreTexts.isEmpty();
        }

        void applyTranslations(List<String> translatedTexts) {
            if (translatedTexts == null) return;
            int n = Math.min(slots.size(), translatedTexts.size());
            for (int i = 0; i < n; i++) {
                String tr = translatedTexts.get(i);
                if (tr == null) continue;
                TextSlot slot = slots.get(i);
                try {
                    slot.textField.set(slot.textNode, slot.leadingWs + tr + slot.trailingWs);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }

        void attachClonedPage() {
            if (webPage != null && cachedPageField != null && clonedPage != null) {
                try {
                    cachedPageField.set(webPage, clonedPage);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }
    }

    private static final ConcurrentHashMap<Class<?>, Field[]> FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> NON_TRANSLATABLE = Collections.unmodifiableSet(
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

    private InstantViewTranslator() {}

    static Object unwrapWebPage(Object response, Class<?> webPageClass, String cachedPageFieldName) {
        if (response == null) return null;
        if (findField(response.getClass(), cachedPageFieldName) != null) {
            return response;
        }
        if (webPageClass != null) {
            for (Class<?> c = response.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    if (!webPageClass.isAssignableFrom(f.getType())) continue;
                    try {
                        f.setAccessible(true);
                        Object candidate = f.get(response);
                        if (candidate != null) return candidate;
                    } catch (Throwable ignored) {}
                }
            }
        }
        Field named = findField(response.getClass(), "webpage");
        if (named != null) {
            try {
                Object candidate = named.get(response);
                if (candidate != null) return candidate;
            } catch (Throwable ignored) {}
        }
        for (Class<?> c = response.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                try {
                    f.setAccessible(true);
                    Object candidate = f.get(response);
                    if (candidate != null && findField(candidate.getClass(), cachedPageFieldName) != null) {
                        return candidate;
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    static PreparedPage prepare(
            Object webPage,
            TranslatorConfig.State state,
            FieldNames names,
            String textPlainClassSimpleOrFqcn) {
        return prepare(webPage, null, state, names, textPlainClassSimpleOrFqcn);
    }

    static PreparedPage prepare(
            Object webPageOrResponse,
            Class<?> webPageClass,
            TranslatorConfig.State state,
            FieldNames names,
            String textPlainClassSimpleOrFqcn) {
        if (webPageOrResponse == null || state == null || !state.translateInstantView) return null;
        FieldNames safeNames = names != null ? names : new FieldNames("cached_page", "blocks", "text");
        Object webPage = unwrapWebPage(webPageOrResponse, webPageClass, safeNames.cachedPageField);
        if (webPage == null) return null;
        Field cpField = findField(webPage.getClass(), safeNames.cachedPageField);
        if (cpField == null) return null;
        Object pageObj;
        try {
            pageObj = cpField.get(webPage);
        } catch (Throwable ignored) {
            return null;
        }
        if (pageObj == null) return null;

        Field blocksField = findField(pageObj.getClass(), safeNames.blocksField);
        if (blocksField == null) return null;
        Object rawBlocks;
        try {
            rawBlocks = blocksField.get(pageObj);
        } catch (Throwable ignored) {
            return null;
        }
        if (!(rawBlocks instanceof List) || ((List<?>) rawBlocks).isEmpty()) {
            return null;
        }

        Object clonedPage = newInstanceNoArg(pageObj.getClass());
        if (clonedPage == null) return null;

        String pkgPrefix = extractPackageOrOuterPrefix(pageObj.getClass());
        List<String> coreTexts = new ArrayList<>();
        List<TextSlot> slots = new ArrayList<>();
        IdentityHashMap<Object, Object> visited = new IdentityHashMap<>();
        visited.put(pageObj, clonedPage);

        for (Field f : getClonableFields(pageObj.getClass())) {
            try {
                Object val = f.get(pageObj);
                if (f.getName().equals(blocksField.getName()) && val instanceof List) {
                    List<?> srcList = (List<?>) val;
                    ArrayList<Object> clonedBlocks = new ArrayList<>(srcList.size());
                    for (Object b : srcList) {
                        clonedBlocks.add(cloneNode(
                                b, visited, pkgPrefix, safeNames.textPlainField,
                                textPlainClassSimpleOrFqcn, false, state, coreTexts, slots));
                    }
                    f.set(clonedPage, clonedBlocks);
                } else if (val instanceof List) {
                    f.set(clonedPage, new ArrayList<>((List<?>) val));
                } else {
                    f.set(clonedPage, val);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        if (coreTexts.isEmpty()) return null;
        return new PreparedPage(webPage, cpField, clonedPage, coreTexts, slots);
    }

    private static Object cloneNode(
            Object node,
            IdentityHashMap<Object, Object> visited,
            String pkgPrefix,
            String textPlainFieldName,
            String textPlainClassHint,
            boolean skipTranslate,
            TranslatorConfig.State state,
            List<String> coreTexts,
            List<TextSlot> slots) {
        if (node == null) return null;
        if (visited.containsKey(node)) return visited.get(node);

        Class<?> cls = node.getClass();
        String clsName = cls.getName();
        if (!isClonableIvClass(clsName, pkgPrefix)) {
            return node;
        }
        Object copy = newInstanceNoArg(cls);
        if (copy == null) {
            visited.put(node, node);
            return node;
        }
        visited.put(node, copy);

        String simple = extractSimpleInnerName(clsName, pkgPrefix);
        boolean childSkip = skipTranslate || NON_TRANSLATABLE.contains(simple);
        boolean isTextPlain = isTextPlainClass(cls, simple, textPlainClassHint, textPlainFieldName);

        for (Field f : getClonableFields(cls)) {
            try {
                Object val = f.get(node);
                if (val == null) {
                    f.set(copy, null);
                } else if (isTextPlain && !childSkip
                        && f.getType() == String.class
                        && f.getName().equals(textPlainFieldName)) {
                    String raw = (String) val;
                    f.set(copy, raw);
                    recordSlot(copy, f, raw, state, coreTexts, slots);
                } else if (val instanceof List) {
                    List<?> srcList = (List<?>) val;
                    ArrayList<Object> clonedList = new ArrayList<>(srcList.size());
                    for (Object el : srcList) {
                        clonedList.add(cloneNode(
                                el, visited, pkgPrefix, textPlainFieldName,
                                textPlainClassHint, childSkip, state, coreTexts, slots));
                    }
                    f.set(copy, clonedList);
                } else if (isClonableIvClass(val.getClass().getName(), pkgPrefix)) {
                    boolean fieldSkip = "parentRichText".equals(f.getName()) ? skipTranslate : childSkip;
                    f.set(copy, cloneNode(
                            val, visited, pkgPrefix, textPlainFieldName,
                            textPlainClassHint, fieldSkip, state, coreTexts, slots));
                } else {
                    f.set(copy, val);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        return copy;
    }

    private static boolean isTextPlainClass(
            Class<?> cls, String simple, String hint, String textFieldName) {
        if ("textPlain".equals(simple)) return true;
        if (hint != null && !hint.isEmpty()) {
            return cls.getName().equals(hint) || simple.equals(hint);
        }
        // Fallback only when no resolved textPlain class hint is provided.
        Field[] declared = cls.getDeclaredFields();
        int nonStaticCount = 0;
        boolean matchesField = false;
        for (Field f : declared) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            nonStaticCount++;
            if (f.getType() == String.class && f.getName().equals(textFieldName)) {
                matchesField = true;
            }
        }
        return nonStaticCount == 1 && matchesField;
    }

    private static void recordSlot(
            Object node,
            Field field,
            String raw,
            TranslatorConfig.State state,
            List<String> coreTexts,
            List<TextSlot> slots) {
        if (raw == null || raw.isEmpty()) return;
        int len = raw.length();
        int start = 0;
        while (start < len && Character.isWhitespace(raw.charAt(start))) start++;
        if (start >= len) return;
        int end = len;
        while (end > start && Character.isWhitespace(raw.charAt(end - 1))) end--;
        String core = raw.substring(start, end);
        if (TranslatorEngine.shouldSkipTranslation(core)) return;
        String script = BubbleLangDetector.detectUnambiguousScript(core);
        if (!script.isEmpty() && BubbleLangDetector.isIgnoredLanguage(state, script)) return;
        coreTexts.add(core);
        slots.add(new TextSlot(
                node, field,
                start > 0 ? raw.substring(0, start) : "",
                end < len ? raw.substring(end) : ""));
    }

    private static boolean isClonableIvClass(String clsName, String pkgPrefix) {
        if (clsName == null || clsName.isEmpty()) return false;
        if (clsName.startsWith("java.") || clsName.startsWith("android.")
                || clsName.startsWith("androidx.") || clsName.startsWith("kotlin.")) {
            return false;
        }
        if (pkgPrefix != null && !pkgPrefix.isEmpty()) {
            return clsName.startsWith(pkgPrefix);
        }
        // R8-repackaged default-package TL classes (e.g. Nekogram `jnd`, `ujd`)
        return clsName.indexOf('.') < 0;
    }

    private static String extractPackageOrOuterPrefix(Class<?> pageCls) {
        String name = pageCls.getName();
        int dollar = name.lastIndexOf('$');
        if (dollar >= 0) return name.substring(0, dollar + 1);
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(0, dot + 1) : "";
    }

    private static String extractSimpleInnerName(String clsName, String prefix) {
        return clsName.startsWith(prefix) ? clsName.substring(prefix.length()) : clsName;
    }

    private static Field findField(Class<?> cls, String name) {
        Field f = ReflectHelper.findFieldIfExists(cls, name);
        if (f != null) {
            try {
                f.setAccessible(true);
            } catch (Throwable ignored) {}
        }
        return f;
    }

    private static Field[] getClonableFields(Class<?> cls) {
        Field[] cached = FIELDS_CACHE.get(cls);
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
        FIELDS_CACHE.put(cls, arr);
        return arr;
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
}
