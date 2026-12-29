package com.magiii.televipnext.features.messages;

import android.graphics.Paint;
import android.text.Editable;
import android.text.Selection;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Sanitizes abusive Unicode (Zalgo stacks, glitch enclosing ornaments, bidi spoofing overrides,
 * invisible filler/tag spam, and ultra-wide ligature bombs) across every Telegram display surface:
 * <ul>
 *     <li>User display names via {@code ContactsController.formatName} (non-destructive)</li>
 *     <li>Headers, group/channel titles, member lists &amp; admin ranks via {@code SimpleTextView.setText}</li>
 *     <li>Chat bubbles, dialog list, bios, quotes, polls &amp; ranks via {@code Emoji.replaceEmoji}</li>
 *     <li>Message bodies &amp; media captions via {@code MessageObject.<init>} with {@code MessageEntity} remapping</li>
 * </ul>
 */
public final class ZalgoFilterHooks {

    private static final String INVISIBLE_NAME_FALLBACK = "\u2800";
    private static volatile boolean initialized = false;
    private static final int CLEAN_CACHE_MAX = 256;
    private static final int CLEAN_CACHE_MAX_LEN = 256;
    private static final java.util.Map<String, Boolean> CLEAN_SINGLE_LINE_CACHE =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, Boolean>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Boolean> eldest) {
                    return size() > CLEAN_CACHE_MAX;
                }
            });
    private static final java.util.Map<String, Boolean> CLEAN_MULTILINE_CACHE =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<String, Boolean>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Boolean> eldest) {
                    return size() > CLEAN_CACHE_MAX;
                }
            });
    private static final Object[] MSG_STRIPES = new Object[16];

    static {
        for (int i = 0; i < MSG_STRIPES.length; i++) {
            MSG_STRIPES[i] = new Object();
        }
    }

    static String sanitizeNonEmptyName(String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        String cleaned = ZalgoSanitizer.sanitizeSingleLine(raw);
        if (cleaned == null || isTrimEmpty(cleaned)) {
            return INVISIBLE_NAME_FALLBACK;
        }
        return cleaned;
    }

    private static boolean isTrimEmpty(String s) {
        int len = s.length();
        for (int i = 0; i < len; i++) {
            if (s.charAt(i) > ' ') {
                return false;
            }
        }
        return true;
    }

    private static boolean isCachedCleanOrNeedsSanitize(String s, boolean singleLine) {
        if (s == null || s.isEmpty()) return false;
        java.util.Map<String, Boolean> cache = singleLine ? CLEAN_SINGLE_LINE_CACHE : CLEAN_MULTILINE_CACHE;
        if (s.length() <= CLEAN_CACHE_MAX_LEN) {
            Boolean clean = cache.get(s);
            if (Boolean.TRUE.equals(clean)) return false;
        }
        boolean needs = ZalgoSanitizer.needsSanitization(s, singleLine);
        if (!needs && s.length() <= CLEAN_CACHE_MAX_LEN) {
            cache.put(s, Boolean.TRUE);
        }
        return needs;
    }

    private ZalgoFilterHooks() {}

    public static boolean isEnabled() {
        return ConfigManager.filterZalgoText != null && ConfigManager.filterZalgoText.isEnable();
    }

    public static void init() {
        if (initialized) return;
        synchronized (ZalgoFilterHooks.class) {
            if (initialized) return;
            boolean anyHooked = false;
            anyHooked |= hookMessageObject();
            anyHooked |= hookContactsFormatName();
            anyHooked |= hookUserObjectFirstName();
            anyHooked |= hookSimpleTextView();
            anyHooked |= hookSpoilersTextView();
            anyHooked |= hookStaticLayoutEx();
            anyHooked |= hookEmojiReplace();
            if (anyHooked) {
                initialized = true;
            }
        }
    }

    public static void refreshLiveViews() {
        try {
            MessageFilterHooks.refreshVisibleViews();
            NotificationCenter.postDialogsNeedReload(UserConfig.getSelectedAccount());
        } catch (Throwable ignored) {}
    }

    private static boolean hookMessageObject() {
        try {
            Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
            Class<?> tlMsgCls = ClassLoad.getClass(ClassNames.MESSAGE, Utils.classLoader, false);
            if (msgObjCls == null || tlMsgCls == null) return false;

            BaseMethodHook hook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isEnabled() || param.args == null) return;
                    for (Object arg : param.args) {
                        if (arg != null && tlMsgCls.isInstance(arg)) {
                            sanitizeTlMessage(arg);
                        }
                    }
                }
            };
            Constructor<?>[] ctors = msgObjCls.getDeclaredConstructors();
            for (Constructor<?> ctor : ctors) {
                HMethod.hookConstructor(ctor, hook);
            }
            return ctors.length > 0;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean hookContactsFormatName() {
        try {
            Class<?> ccCls = ClassLoad.getClass(ClassNames.CONTACTS_CONTROLLER, Utils.classLoader, false);
            if (ccCls == null) return false;

            String coreName = Obfuscate.getMethodName("ContactsController", "formatNameCore");
            String fallbackName = Obfuscate.getMethodName("ContactsController", "formatName");
            Method target = findFormatNameMethod(ccCls, coreName);
            if (target == null && fallbackName != null && !fallbackName.equals(coreName)) {
                target = findFormatNameMethod(ccCls, fallbackName);
            }
            if (target == null && !"formatName".equals(coreName) && !"formatName".equals(fallbackName)) {
                target = findFormatNameMethod(ccCls, "formatName");
            }
            if (target == null) return false;

            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isEnabled()) return;
                    Object res = param.getResult();
                    if (!(res instanceof String)) return;
                    String raw = (String) res;
                    if (raw.isEmpty()) return;
                    if (!isCachedCleanOrNeedsSanitize(raw, true) && !isTrimEmpty(raw)) return;
                    String cleaned = sanitizeNonEmptyName(raw);
                    if (cleaned != raw) {
                        param.setResult(cleaned);
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Method findFormatNameMethod(Class<?> ccCls, String methodName) {
        if (methodName == null || methodName.isEmpty()) return null;
        Method fallback2 = null;
        for (Method m : ccCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != String.class) continue;
            if (!methodName.equals(m.getName())) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 3) {
                int strCount = 0;
                int intCount = 0;
                for (Class<?> c : p) {
                    if (c == String.class) strCount++;
                    else if (c == int.class) intCount++;
                }
                if (strCount == 2 && intCount == 1) {
                    return m;
                }
            } else if (p.length == 2 && p[0] == String.class && p[1] == String.class) {
                fallback2 = m;
            }
        }
        return fallback2;
    }

    private static boolean hookUserObjectFirstName() {
        try {
            Class<?> uoCls = ClassLoad.getClass(ClassNames.USER_OBJECT, Utils.classLoader, false);
            Class<?> userCls = ClassLoad.getClass(ClassNames.TLRPC_USER, Utils.classLoader, false);
            if (uoCls == null || userCls == null) return false;

            String fnName = Obfuscate.getMethodName("UserObject", "getFirstName");
            Method target = ReflectHelper.findMethodExactIfExists(uoCls, fnName, userCls, boolean.class);
            if (target == null && !"getFirstName".equals(fnName)) {
                target = ReflectHelper.findMethodExactIfExists(uoCls, "getFirstName", userCls, boolean.class);
            }
            if (target == null) return false;

            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isEnabled()) return;
                    Object res = param.getResult();
                    if (!(res instanceof String)) return;
                    String raw = (String) res;
                    if (raw.isEmpty()) return;
                    if (!isCachedCleanOrNeedsSanitize(raw, true) && !isTrimEmpty(raw)) return;
                    String cleaned = sanitizeNonEmptyName(raw);
                    if (cleaned != raw) {
                        param.setResult(cleaned);
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean hookSpoilersTextView() {
        try {
            Class<?> spCls = ClassLoad.getClass(ClassNames.SPOILERS_TEXT_VIEW, Utils.classLoader, false);
            if (spCls == null) return false;

            Method target = ReflectHelper.findMethodExactIfExists(
                    spCls, "setText", CharSequence.class, TextView.BufferType.class);
            if (target == null) return false;

            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isEnabled() || param.args == null || param.args.length < 1) return;
                    if (param.thisObject instanceof EditText) return;
                    Object arg0 = param.args[0];
                    if (!(arg0 instanceof CharSequence)) return;
                    CharSequence cs = (CharSequence) arg0;
                    if (!ZalgoSanitizer.needsSanitization(cs, false)) return;
                    if (isLiveEditBuffer(cs)) return;
                    CharSequence cleaned = sanitizeCharSequence(cs, false);
                    if (cleaned != cs) {
                        param.args[0] = cleaned;
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static boolean hookStaticLayoutEx() {
        try {
            Class<?> slCls = ClassLoad.getClass(ClassNames.STATIC_LAYOUT_EX, Utils.classLoader, false);
            if (slCls == null) return false;

            String m1Name = Obfuscate.getMethodName("StaticLayoutEx", "createStaticLayout");
            String m2Name = Obfuscate.getMethodName("StaticLayoutEx", "createStaticLayout2");
            Method m1 = findStaticLayoutExLeaf(slCls, m1Name);
            if (m1 == null && !"createStaticLayout".equals(m1Name)) {
                m1 = findStaticLayoutExLeaf(slCls, "createStaticLayout");
            }
            Method m2 = findStaticLayoutExLeaf(slCls, m2Name);
            if (m2 == null && !"createStaticLayout2".equals(m2Name)) {
                m2 = findStaticLayoutExLeaf(slCls, "createStaticLayout2");
            }

            BaseMethodHook hook = new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isEnabled() || param.args == null || param.args.length < 2) return;
                    Object arg0 = param.args[0];
                    if (!(arg0 instanceof CharSequence)) return;
                    CharSequence cs = (CharSequence) arg0;
                    if (!ZalgoSanitizer.needsSanitization(cs, false)) return;
                    if (isLiveEditBuffer(cs)) return;
                    CharSequence cleaned = sanitizeCharSequence(cs, false);
                    if (cleaned != cs) {
                        param.args[0] = cleaned;
                    }
                }
            };
            boolean hooked = false;
            if (m1 != null) {
                HMethod.hookMethod(m1, hook);
                hooked = true;
            }
            if (m2 != null && !m2.equals(m1)) {
                HMethod.hookMethod(m2, hook);
                hooked = true;
            }
            return hooked;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Method findStaticLayoutExLeaf(Class<?> slCls, String methodName) {
        if (methodName == null || methodName.isEmpty()) return null;
        Method best = null;
        for (Method m : slCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != StaticLayout.class) continue;
            if (!methodName.equals(m.getName())) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length >= 4 && p[0] == CharSequence.class && p[1] == TextPaint.class) {
                if (best == null || p.length > best.getParameterTypes().length) {
                    best = m;
                }
            }
        }
        return best;
    }

    private static boolean hookSimpleTextView() {
        try {
            Class<?> stvCls = ClassLoad.getClass("org.telegram.ui.ActionBar.SimpleTextView", Utils.classLoader, false);
            if (stvCls == null) return false;

            String setText2 = Obfuscate.getMethodName("SimpleTextView", "setTextForce");
            Method target = findSimpleTextViewSetText2(stvCls, setText2);
            if (target == null) {
                target = findSimpleTextViewSetText2(stvCls, "setText");
            }
            if (target == null) {
                // Fallback: unique non-static (CharSequence, boolean) -> boolean method on SimpleTextView
                for (Method m : stvCls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                        Class<?>[] p = m.getParameterTypes();
                        if (p.length == 2 && p[0] == CharSequence.class && p[1] == boolean.class) {
                            target = m;
                            break;
                        }
                    }
                }
            }
            if (target == null) return false;

            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isEnabled() || param.args == null || param.args.length < 1) return;
                    Object arg0 = param.args[0];
                    if (!(arg0 instanceof CharSequence)) return;
                    CharSequence cs = (CharSequence) arg0;
                    if (!ZalgoSanitizer.needsSanitization(cs, false)) return;
                    CharSequence cleaned = sanitizeCharSequence(cs, false);
                    if (cleaned != cs) {
                        param.args[0] = cleaned;
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Method findSimpleTextViewSetText2(Class<?> stvCls, String methodName) {
        if (methodName == null || methodName.isEmpty()) return null;
        return ReflectHelper.findMethodExactIfExists(stvCls, methodName, CharSequence.class, boolean.class);
    }

    private static boolean hookEmojiReplace() {
        try {
            Class<?> emojiCls = ClassLoad.getClass(ClassNames.EMOJI, Utils.classLoader, false);
            if (emojiCls == null) return false;

            String coreName = Obfuscate.getMethodName("Emoji", "replaceEmojiCore");
            Method target = findEmojiReplaceLeaf(emojiCls, coreName);
            if (target == null && !"replaceEmoji".equals(coreName)) {
                target = findEmojiReplaceLeaf(emojiCls, "replaceEmoji");
            }
            if (target == null) return false;

            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isEnabled() || param.args == null || param.args.length < 3) return;
                    Object arg0 = param.args[0];
                    if (!(arg0 instanceof CharSequence)) return;
                    CharSequence cs = (CharSequence) arg0;
                    if (!ZalgoSanitizer.needsSanitization(cs, false)) return;
                    if (isLiveEditBuffer(cs)) return;

                    boolean createNew = Boolean.TRUE.equals(param.args[2]);
                    if (!createNew && cs instanceof SpannableStringBuilder) {
                        try {
                            sanitizeSpannableInPlace((SpannableStringBuilder) cs, false);
                            return;
                        } catch (Throwable ignored) {}
                    }
                    CharSequence cleaned = sanitizeCharSequence(cs, false);
                    if (cleaned != cs) {
                        param.args[0] = cleaned;
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private static Method findEmojiReplaceLeaf(Class<?> emojiCls, String methodName) {
        if (methodName == null || methodName.isEmpty()) return null;
        Method best = null;
        for (Method m : emojiCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != CharSequence.class) continue;
            if (!methodName.equals(m.getName())) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length >= 3
                    && p[0] == CharSequence.class
                    && p[1] == Paint.FontMetricsInt.class
                    && p[2] == boolean.class) {
                if (best == null || p.length > best.getParameterTypes().length) {
                    best = m;
                }
            }
        }
        return best;
    }

    private static boolean isLiveEditBuffer(CharSequence cs) {
        if (!(cs instanceof Editable)) return false;
        if (Selection.getSelectionStart(cs) >= 0 || Selection.getSelectionEnd(cs) >= 0) {
            return true;
        }
        Editable ed = (Editable) cs;
        return ed.getSpans(0, ed.length(), TextWatcher.class).length > 0;
    }

    static CharSequence sanitizeCharSequence(CharSequence cs, boolean singleLine) {
        if (cs == null || !ZalgoSanitizer.needsSanitization(cs, singleLine)) {
            return cs;
        }
        String raw = cs.toString();
        ZalgoSanitizer.SanitizeResult res = ZalgoSanitizer.sanitizeWithMap(raw, singleLine);
        if (!res.modified) {
            return cs;
        }
        if (!(cs instanceof Spanned)) {
            return res.text;
        }
        Spanned spanned = (Spanned) cs;
        SpannableStringBuilder out = new SpannableStringBuilder(res.text);
        Object[] spans = spanned.getSpans(0, raw.length(), Object.class);
        if (spans != null) {
            int maxOrig = res.origToNew.length - 1;
            int outLen = out.length();
            for (Object span : spans) {
                if (span == null) continue;
                int s = spanned.getSpanStart(span);
                int e = spanned.getSpanEnd(span);
                int flags = spanned.getSpanFlags(span);
                if (s < 0 || e < s) continue;
                int ns = res.origToNew[Math.min(s, maxOrig)];
                int ne = res.origToNew[Math.min(e, maxOrig)];
                if (ns < 0) ns = 0;
                if (ne > outLen) ne = outLen;
                if (ne < ns) ne = ns;
                if (s < e && ns == ne) continue;
                try {
                    out.setSpan(span, ns, ne, flags);
                } catch (Throwable ignored) {}
            }
        }
        return out;
    }

    static void sanitizeSpannableInPlace(SpannableStringBuilder ssb, boolean singleLine) {
        if (ssb == null || !ZalgoSanitizer.needsSanitization(ssb, singleLine)) {
            return;
        }
        String raw = ssb.toString();
        ZalgoSanitizer.SanitizeResult res = ZalgoSanitizer.sanitizeWithMap(raw, singleLine);
        if (!res.modified) {
            return;
        }
        int delEnd = -1;
        int delStart = -1;
        for (int end = raw.length(); end > 0; ) {
            int cp = Character.codePointBefore(raw, end);
            int cc = Character.charCount(cp);
            int start = end - cc;
            int mappedStart = res.origToNew[start];
            int mappedEnd = res.origToNew[end];
            if (mappedStart == mappedEnd) {
                if (delEnd < 0) {
                    delEnd = end;
                }
                delStart = start;
            } else {
                if (delEnd >= 0) {
                    ssb.delete(delStart, delEnd);
                    delEnd = -1;
                    delStart = -1;
                }
                if (mappedEnd - mappedStart == 1
                        && (cc != 1 || res.text.charAt(mappedStart) != raw.charAt(start))) {
                    ssb.replace(start, end, String.valueOf(res.text.charAt(mappedStart)));
                }
            }
            end = start;
        }
        if (delEnd >= 0) {
            ssb.delete(delStart, delEnd);
        }
    }

    static void sanitizeTlMessage(Object tlMsg) {
        if (tlMsg == null) return;
        try {
            String raw = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
            if (!isCachedCleanOrNeedsSanitize(raw, false)) {
                return;
            }
            ZalgoSanitizer.SanitizeResult res = ZalgoSanitizer.sanitizeWithMap(raw, false);
            if (!res.modified) {
                return;
            }

            synchronized (MSG_STRIPES[System.identityHashCode(tlMsg) & (MSG_STRIPES.length - 1)]) {
                String current = MappedReflect.getString(tlMsg, "TLRPC$Message", "message");
                if (!raw.equals(current)) {
                    return;
                }
                Object rawEntities = MappedReflect.getObject(tlMsg, "TLRPC$Message", "entities");
                ArrayList<Object> clonedEntities = null;
                if (rawEntities instanceof List<?>) {
                    List<?> entities = (List<?>) rawEntities;
                    clonedEntities = new ArrayList<>(entities.size());
                    for (int i = 0; i < entities.size(); i++) {
                        Object ent = entities.get(i);
                        if (ent == null) continue;
                        Object copy = cloneEntity(ent);
                        if (copy == null) {
                            return;
                        }
                        int offset = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "offset", -1);
                        int length = MappedReflect.getInt(ent, "TLRPC$MessageEntity", "length", -1);
                        if (offset >= 0 && length > 0) {
                            int[] remapped = ZalgoSanitizer.remapEntityRange(res.origToNew, offset, length);
                            if (remapped[1] <= 0) {
                                continue;
                            }
                            MappedReflect.setInt(copy, "TLRPC$MessageEntity", "offset", remapped[0]);
                            MappedReflect.setInt(copy, "TLRPC$MessageEntity", "length", remapped[1]);
                        }
                        clonedEntities.add(copy);
                    }
                }
                if (clonedEntities != null) {
                    MappedReflect.setObject(tlMsg, "TLRPC$Message", "entities", clonedEntities);
                }
                MappedReflect.setObject(tlMsg, "TLRPC$Message", "message", res.text);
            }
        } catch (Throwable ignored) {}
    }

    private static Object cloneEntity(Object ent) {
        try {
            Object copy = ReflectHelper.allocateInstance(ent.getClass());
            if (copy == null) return null;
            for (Class<?> c = ent.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    f.set(copy, f.get(ent));
                }
            }
            return copy;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
