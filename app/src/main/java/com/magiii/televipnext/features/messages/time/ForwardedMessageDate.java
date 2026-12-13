package com.magiii.televipnext.features.messages.time;

import android.content.Context;
import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.calendar.CalendarDate;
import com.magiii.televipnext.core.calendar.ConverterCalendar;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.xposed.pipelines.MessageBubblePipeline;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.LocaleController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Displays the original send date and time in Telegram's "Forwarded from" message header,
 * inspired by Telegram X's forward timestamp.
 */
public class ForwardedMessageDate {

    public static volatile boolean loaded;

    static final String STYLED_SEPARATOR = "  \u00b7  ";

    /** Marker subclass of RelativeSizeSpan so repeated ViewHolder rebinds never re-style or shrink text. */
    static final class ForwardedDateStyleSpan extends RelativeSizeSpan {
        ForwardedDateStyleSpan() {
            super(0.85f);
        }
    }

    private static volatile boolean reflectionInitialized;
    private static Field hasPsaHintField;
    private static Field cachedFwdFromField;
    private static Field cachedFwdDateField;

    public static boolean isEnabled() {
        return ConfigManager.showForwardedDate != null
                && ConfigManager.showForwardedDate.isEnable();
    }

    public static void init() {
        if (loaded) return;
        try {
            Class<?> cellCls = ClassLoad.getClass(ClassNames.CHAT_MESSAGE_CELL);
            Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT);
            if (cellCls == null || msgObjCls == null) return;

            Method target = findGetForwardedMessageTextMethod(cellCls, msgObjCls);
            if (target == null) return;

            loaded = true;
            HMethod.hookMethod(target, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isEnabled()) return;
                    try {
                        applyForwardedDate(param);
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
            MessageBubblePipeline.registerCellBindObserver((cell, msgObj) -> {
                if (!isEnabled() || cell == null) return;
                styleForwardedNameLayout(cell);
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyForwardedDate(BaseMethodHook.MethodHookParam param) {
        Object resObj = param.getResult();
        if (!(resObj instanceof String)) return;
        String baseTitle = (String) resObj;
        if (baseTitle.trim().isEmpty()) return;

        if (param.args == null || param.args.length == 0 || param.args[0] == null) return;
        Object cell = param.thisObject;
        if (cell == null) return;

        ensureCellReflection(cell.getClass());
        if (hasPsaHintField != null) {
            try {
                if (hasPsaHintField.getBoolean(cell)) {
                    return;
                }
            } catch (Throwable ignored) {}
        }

        MessageObject msgObj = new MessageObject(param.args[0]);
        TLRPC.Message owner = msgObj.getMessageOwner();
        if (owner == null || owner.get_Message() == null) return;

        long fwdEpochSec = extractForwardDate(owner);
        if (fwdEpochSec <= 0L) return;

        Context ctx = null;
        if (cell instanceof View) {
            ctx = ((View) cell).getContext();
        }
        if (ctx == null) {
            ctx = Utils.getCurrentActivity();
        }
        boolean is24Hour = ctx == null || DateFormat.is24HourFormat(ctx);

        Locale locale = null;
        try {
            locale = new LocaleController().getCurrentLocale();
        } catch (Throwable ignored) {}
        if (locale == null) {
            locale = Locale.getDefault();
        }

        long nowMillis = System.currentTimeMillis();
        String yesterdayPrefix = null;
        try {
            yesterdayPrefix = Translator.getOrDefault(Keys.YesterdayAt, "Yesterday at ");
        } catch (Throwable ignored) {}

        ForwardedMessageDateFormatter.CustomDay customDate = null;
        ForwardedMessageDateFormatter.CustomDay customNow = null;
        try {
            if (ConfigManager.customCalendar != null && ConfigManager.customCalendar.getIntValue() != 0) {
                CalendarDate cd = ConverterCalendar.toCalendar(fwdEpochSec * 1000L);
                CalendarDate cn = ConverterCalendar.toCalendar(nowMillis);
                if (cd != null && cn != null) {
                    customDate = new ForwardedMessageDateFormatter.CustomDay(
                            cd.getYear(), cd.getDay(), cd.getMonthName());
                    customNow = new ForwardedMessageDateFormatter.CustomDay(
                            cn.getYear(), cn.getDay(), cn.getMonthName());
                }
            }
        } catch (Throwable ignored) {}

        TimeZone tz = MessageTimeConfig.resolveTimeZone();
        String formatted = ForwardedMessageDateFormatter.formatDate(
                fwdEpochSec,
                nowMillis,
                is24Hour,
                locale,
                tz,
                yesterdayPrefix,
                customDate,
                customNow);
        if (formatted == null || formatted.isEmpty()) return;

        param.setResult(ForwardedMessageDateFormatter.formatHeader(baseTitle, formatted));
    }

    /**
     * Pure-Java idempotency guard: returns {@code true} if {@code text} already carries our
     * {@link ForwardedDateStyleSpan} marker or already uses the expanded {@link #STYLED_SEPARATOR}.
     */
    static boolean isHeaderAlreadyStyled(CharSequence text) {
        if (text == null) return false;
        if (text instanceof Spanned) {
            if (((Spanned) text).getSpans(0, text.length(), ForwardedDateStyleSpan.class).length > 0) {
                return true;
            }
        }
        String str = text.toString();
        int lastStyled = str.lastIndexOf(STYLED_SEPARATOR);
        if (lastStyled <= 0) return false;
        int lastRaw = str.lastIndexOf(ForwardedMessageDateFormatter.HEADER_SEPARATOR);
        return lastRaw <= lastStyled + 1;
    }

    static int findTrailingSeparatorIndex(CharSequence text) {
        if (text == null) return -1;
        String str = text.toString();
        int lastStyled = str.lastIndexOf(STYLED_SEPARATOR);
        int sepIdx = str.lastIndexOf(ForwardedMessageDateFormatter.HEADER_SEPARATOR);
        if (sepIdx <= 0) return -1;
        if (lastStyled > 0 && sepIdx <= lastStyled + 1) {
            return -1;
        }
        return sepIdx;
    }

    /**
     * Pure-Java idempotent spacer transform: converts a single unstyled {@code " · "} into
     * {@code "  ·  "} exactly once without ever growing spaces on repeated calls.
     */
    static String formatStyledHeaderOnce(CharSequence text) {
        if (text == null) return null;
        String str = text.toString();
        if (isHeaderAlreadyStyled(str)) return str;
        int sepIdx = findTrailingSeparatorIndex(str);
        if (sepIdx <= 0) return null;
        int sepEnd = sepIdx + ForwardedMessageDateFormatter.HEADER_SEPARATOR.length();
        return str.substring(0, sepIdx) + STYLED_SEPARATOR + str.substring(sepEnd);
    }

    /**
     * Styles the appended forwarded-date suffix inside {@code ChatMessageCell.forwardedNameLayout[0]}
     * with smaller muted typography and breathing room (FR-050), strictly idempotent across rebinds.
     */
    private static void styleForwardedNameLayout(Object cell) {
        try {
            Object raw = MappedReflect.getObject(cell, "ChatMessageCell", "forwardedNameLayout");
            if (!(raw instanceof StaticLayout[])) return;
            StaticLayout[] layouts = (StaticLayout[]) raw;
            if (layouts.length == 0 || layouts[0] == null) return;
            StaticLayout first = layouts[0];
            CharSequence text = first.getText();
            if (text == null || isHeaderAlreadyStyled(text)) return;
            int sepIdx = findTrailingSeparatorIndex(text);
            if (sepIdx <= 0) return;

            SpannableStringBuilder sb = new SpannableStringBuilder(text);
            int sepEnd = sepIdx + ForwardedMessageDateFormatter.HEADER_SEPARATOR.length();
            // Add subtle extra breathing space around the dot separator (idempotent via marker span + guard)
            sb.replace(sepIdx, sepEnd, STYLED_SEPARATOR);
            int styledStart = sepIdx;
            int styledEnd = sb.length();

            TextPaint paint = first.getPaint();
            int baseColor = paint != null ? paint.getColor() : 0xFF777777;
            int mutedColor = Color.argb(
                    Math.max(125, Math.round(Color.alpha(baseColor) * 0.66f)),
                    Color.red(baseColor),
                    Color.green(baseColor),
                    Color.blue(baseColor));
            sb.setSpan(new ForwardedDateStyleSpan(), styledStart, styledEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(mutedColor), styledStart, styledEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            int width = Math.max(first.getWidth(), 1);
            if (paint != null) {
                StaticLayout rebuilt = StaticLayout.Builder
                        .obtain(sb, 0, sb.length(), paint, width)
                        .setAlignment(first.getAlignment())
                        .setLineSpacing(first.getSpacingAdd(), first.getSpacingMultiplier())
                        .setIncludePad(false)
                        .setMaxLines(Math.max(1, first.getLineCount()))
                        .build();
                layouts[0] = rebuilt;
            }
        } catch (Throwable ignored) {
        }
    }

    private static long extractForwardDate(TLRPC.Message owner) {
        TLRPC.MessageFwdHeader fwdHeader = owner.getFwd_from();
        if (fwdHeader != null) {
            int date = fwdHeader.getDate();
            if (date > 0) return date;
        }

        // Structural reflection fallback if Obfuscate returned an unresolved literal name
        Object rawOwner = owner.get_Message();
        Object rawFwd = resolveRawFwdHeaderFallback(rawOwner);
        if (rawFwd == null) return 0L;

        return resolveRawFwdDateFallback(rawFwd);
    }

    private static Object resolveRawFwdHeaderFallback(Object rawOwner) {
        if (rawOwner == null) return null;
        if (cachedFwdFromField != null) {
            try {
                return cachedFwdFromField.get(rawOwner);
            } catch (Throwable ignored) {}
        }
        try {
            Class<?> fwdCls = ClassLoad.getClass(ClassNames.MESSAGE_FWD_HEADER, Utils.classLoader, false);
            if (fwdCls != null) {
                for (Field f : rawOwner.getClass().getFields()) {
                    if (!Modifier.isStatic(f.getModifiers()) && fwdCls.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        cachedFwdFromField = f;
                        return f.get(rawOwner);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int resolveRawFwdDateFallback(Object rawFwd) {
        if (cachedFwdDateField != null) {
            try {
                return cachedFwdDateField.getInt(rawFwd);
            } catch (Throwable ignored) {}
        }
        String mapped = Obfuscate.getFieldName("TLRPC$MessageFwdHeader", "date");
        Field f = ReflectHelper.findFieldIfExists(rawFwd.getClass(), mapped);
        if (f == null && !"date".equals(mapped)) {
            f = ReflectHelper.findFieldIfExists(rawFwd.getClass(), "date");
        }
        if (f != null && f.getType() == int.class) {
            f.setAccessible(true);
            cachedFwdDateField = f;
            try {
                return f.getInt(rawFwd);
            } catch (Throwable ignored) {}
        }
        return 0;
    }

    private static void ensureCellReflection(Class<?> cellCls) {
        if (reflectionInitialized) return;
        synchronized (ForwardedMessageDate.class) {
            if (reflectionInitialized) return;
            String psaFieldName = Obfuscate.getFieldName("ChatMessageCell", "hasPsaHint");
            Field f = ReflectHelper.findFieldIfExists(cellCls, psaFieldName);
            if (f == null && !"hasPsaHint".equals(psaFieldName)) {
                f = ReflectHelper.findFieldIfExists(cellCls, "hasPsaHint");
            }
            if (f != null && f.getType() == boolean.class) {
                f.setAccessible(true);
                hasPsaHintField = f;
            }
            reflectionInitialized = true;
        }
    }

    private static Method findGetForwardedMessageTextMethod(Class<?> cellCls, Class<?> msgObjCls) {
        String mapped = Obfuscate.getMethodName("ChatMessageCell", "getForwardedMessageText");
        Method direct = findSingleMsgObjStringMethod(cellCls, mapped, msgObjCls);
        if (direct != null) return direct;

        if (!"getForwardedMessageText".equals(mapped)) {
            direct = findSingleMsgObjStringMethod(cellCls, "getForwardedMessageText", msgObjCls);
            if (direct != null) return direct;
        }

        Method uniqueCandidate = null;
        int matches = 0;
        for (Method m : cellCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())) continue;
            if (m.getReturnType() != String.class) continue;
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1 && params[0].equals(msgObjCls)) {
                uniqueCandidate = m;
                matches++;
            }
        }
        if (matches == 1 && uniqueCandidate != null) {
            uniqueCandidate.setAccessible(true);
            return uniqueCandidate;
        }
        return null;
    }

    private static Method findSingleMsgObjStringMethod(Class<?> cellCls, String name, Class<?> msgObjCls) {
        if (name == null || name.isEmpty()) return null;
        Method m = ReflectHelper.findMethodExactIfExists(cellCls, name, msgObjCls);
        if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == String.class) {
            m.setAccessible(true);
            return m;
        }
        return null;
    }
}
