package com.magiii.televipnext.features.ui.font;

import android.app.Application;
import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.widget.TextView;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * 4-layer Xposed-native Custom App Font engine across all 21 Telegram clients:
 * <ul>
 *     <li><b>Zero hooks installed when disabled</b> (no overhead if user never enables Custom Font).</li>
 *     <li><b>Layer 1</b> ({@code AndroidUtilities#getTypeface/getTypeface2/bold/regular}): intercepts
 *         Telegram's internal font loader while strictly bypassing {@code gram.ttf}, {@code num.otf},
 *         and {@code mw_bold*.ttf}.</li>
 *     <li><b>Layer 2</b> ({@code TextPaint} constructors): binds default custom regular typeface on
 *         every {@code TextPaint} (covering all {@code Theme} paints and chat bubbles without touching
 *         shape {@code Paint}s).</li>
 *     <li><b>Layer 3</b> ({@code Paint#setTypeface}): substitutes ONLY snapshotted stock Android
 *         {@code Typeface} instances, leaving custom symbol fonts and live previews untouched.</li>
 *     <li><b>Layer 4</b> ({@code TextView#setTypeface(Typeface, int)}): cleanly substitutes styled
 *         stock/null typefaces with resolved slot + {@code Typeface.NORMAL} to prevent double-bolding.</li>
 * </ul>
 */
public final class CustomFont {

    private static final Object LOCK = new Object();
    private static volatile boolean frameworkHooksInstalled = false;
    private static volatile boolean telegramHooksInstalled = false;
    private static volatile boolean stockSnapshotted = false;

    private static final ThreadLocal<Boolean> BYPASS = new ThreadLocal<>();

    // Snapshotted stock Android Typefaces -> slot constant (IdentityHashMap for reference identity!)
    private static final Map<Typeface, Integer> STOCK_TYPEFACE_SLOTS = new IdentityHashMap<>();
    // Original Typeface per swept Theme TextPaint (WeakHashMap to avoid leaking paints; sentinel for null)
    private static final Object NULL_TYPEFACE_SENTINEL = new Object();
    private static final Map<TextPaint, Object> SWEPT_ORIGINAL_TYPEFACES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile Typeface tfRegular;
    private static volatile Typeface tfBold;
    private static volatile Typeface tfItalic;
    private static volatile Typeface tfBoldItalic;
    private static volatile Typeface tfMono;
    private static volatile boolean active = false;

    private CustomFont() {}

    /**
     * Runs {@code action} with all Custom Font overrides temporarily bypassed (used for loading
     * font files and rendering side-by-side live previews in {@code CustomFontSheet}).
     */
    public static void runWithoutOverride(Runnable action) {
        if (action == null) return;
        Boolean prev = BYPASS.get();
        BYPASS.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            if (prev == null) BYPASS.remove();
            else BYPASS.set(prev);
        }
    }

    /**
     * Called from {@code HookEntry} inside {@code Application.onCreate} BEFORE Telegram constructs
     * {@code Theme} paints or {@code LaunchActivity}.
     */
    public static void initEarly(Application app) {
        if (app == null) return;
        try {
            CustomFontConfig.State state = CustomFontConfig.load(app);
            if (!state.enabled || !state.hasAnyFont()) {
                return;
            }
            if (CustomFontConfig.checkAndArmBootGuard(app)) {
                Logger.w("CustomFont: disabled automatically after previous startup failure");
                return;
            }
            snapshotStockTypefaces();
            if (loadTypefacesFromState(app, state)) {
                installFrameworkHooks();
                MainThread.postDelayed(
                        () -> CustomFontConfig.markBootSucceeded(app), 3500L);
            } else {
                CustomFontConfig.markBootSucceeded(app);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * Called from {@code ConfigManager.readFeature()} once {@code Obfuscate} mappings are ready.
     */
    public static void init() {
        Context ctx = Utils.getCurrentActivity();
        if (ctx != null) {
            CustomFontConfig.markBootSucceeded(ctx);
        }
        CustomFontConfig.State state = CustomFontConfig.load(ctx);
        if (!state.enabled || !state.hasAnyFont()) {
            active = false;
            return;
        }
        snapshotStockTypefaces();
        if (!active && ctx != null) {
            loadTypefacesFromState(ctx, state);
        }
        if (active) {
            installFrameworkHooks();
            installTelegramFontHooks();
        }
    }

    /**
     * Reloads custom fonts immediately after user imports or toggles in Settings, clears
     * Telegram's typeface cache, and sweeps static {@code Theme} {@code TextPaint} fields.
     */
    public static void reloadLiveAndSweep(Context ctx) {
        if (ctx == null) return;
        CustomFontConfig.State state = CustomFontConfig.load(ctx);
        snapshotStockTypefaces();

        if (!state.enabled || !state.hasAnyFont()) {
            active = false;
            tfRegular = null;
            tfBold = null;
            tfItalic = null;
            tfBoldItalic = null;
            tfMono = null;
            clearTelegramTypefaceCache();
            restoreThemeTextPaints();
            return;
        }

        if (loadTypefacesFromState(ctx, state)) {
            installFrameworkHooks();
            installTelegramFontHooks();
            clearTelegramTypefaceCache();
            sweepThemeTextPaints();
        }
    }

    private static void snapshotStockTypefaces() {
        if (stockSnapshotted) return;
        synchronized (LOCK) {
            if (stockSnapshotted) return;
            runWithoutOverride(() -> {
                try {
                    putStock(Typeface.DEFAULT, CustomFontValidator.SLOT_REGULAR);
                    putStock(Typeface.SANS_SERIF, CustomFontValidator.SLOT_REGULAR);
                    putStock(Typeface.DEFAULT_BOLD, CustomFontValidator.SLOT_BOLD);
                    putStock(Typeface.create(Typeface.DEFAULT, Typeface.BOLD), CustomFontValidator.SLOT_BOLD);
                    putStock(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD), CustomFontValidator.SLOT_BOLD);
                    putStock(AndroidHelpers.mediumTypeface(), CustomFontValidator.SLOT_BOLD);
                    putStock(Typeface.create("sans-serif", Typeface.NORMAL), CustomFontValidator.SLOT_REGULAR);
                    putStock(Typeface.create(Typeface.DEFAULT, Typeface.ITALIC), CustomFontValidator.SLOT_ITALIC);
                    putStock(Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC), CustomFontValidator.SLOT_ITALIC);
                    putStock(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC), CustomFontValidator.SLOT_BOLD_ITALIC);
                    putStock(Typeface.create("sans-serif-medium", Typeface.ITALIC), CustomFontValidator.SLOT_BOLD_ITALIC);
                    putStock(Typeface.MONOSPACE, CustomFontValidator.SLOT_MONO);
                } catch (Throwable ignored) {}
            });
            stockSnapshotted = true;
        }
    }

    private static void putStock(Typeface tf, int slot) {
        if (tf != null) {
            STOCK_TYPEFACE_SLOTS.put(tf, slot);
        }
    }

    private static boolean loadTypefacesFromState(Context ctx, CustomFontConfig.State state) {
        final boolean[] loadedAny = {false};
        runWithoutOverride(() -> {
            File regFile = CustomFontConfig.resolveSlotFile(ctx, state.regular);
            File boldFile = CustomFontConfig.resolveSlotFile(ctx, state.bold);
            File italFile = CustomFontConfig.resolveSlotFile(ctx, state.italic);
            File monoFile = CustomFontConfig.resolveSlotFile(ctx, state.mono);

            Typeface reg = regFile != null ? CustomFontValidator.buildTypefaceSafe(regFile, null) : null;
            Typeface bold = boldFile != null ? CustomFontValidator.buildTypefaceSafe(boldFile, null) : null;
            Typeface ital = italFile != null ? CustomFontValidator.buildTypefaceSafe(italFile, null) : null;
            Typeface mono = monoFile != null ? CustomFontValidator.buildTypefaceSafe(monoFile, null) : null;

            // Smart weight/style synthesis when only Regular is imported
            if (bold == null && reg != null) {
                if (state.regular.variableFont && regFile != null) {
                    bold = CustomFontValidator.buildTypefaceSafe(regFile, "'wght' 600");
                }
                if (bold == null) {
                    bold = Typeface.create(reg, Typeface.BOLD);
                }
            }
            if (ital == null && reg != null) {
                ital = Typeface.create(reg, Typeface.ITALIC);
            }
            Typeface boldItal = null;
            if (bold != null) {
                boldItal = Typeface.create(bold, Typeface.ITALIC);
            } else if (ital != null) {
                boldItal = Typeface.create(ital, Typeface.BOLD);
            }

            tfRegular = reg;
            tfBold = bold;
            tfItalic = ital;
            tfBoldItalic = boldItal;
            tfMono = mono; // stays null (stock monospace) unless user explicitly imported Mono!
            loadedAny[0] = (reg != null || bold != null || ital != null || mono != null);
            active = state.enabled && loadedAny[0];
        });
        return loadedAny[0];
    }

    private static Typeface resolveSlotTypeface(int slot) {
        switch (slot) {
            case CustomFontValidator.SLOT_REGULAR: return tfRegular;
            case CustomFontValidator.SLOT_BOLD: return tfBold != null ? tfBold : tfRegular;
            case CustomFontValidator.SLOT_ITALIC: return tfItalic != null ? tfItalic : tfRegular;
            case CustomFontValidator.SLOT_BOLD_ITALIC:
                return tfBoldItalic != null ? tfBoldItalic : (tfBold != null ? tfBold : tfRegular);
            case CustomFontValidator.SLOT_MONO: return tfMono;
            default: return null;
        }
    }

    // -------------------------------------------------------------------------
    // Layers 2, 3, 4: Android Framework TextPaint, Paint, TextView hooks
    // -------------------------------------------------------------------------

    private static void installFrameworkHooks() {
        if (frameworkHooksInstalled) return;
        synchronized (LOCK) {
            if (frameworkHooksInstalled) return;
            frameworkHooksInstalled = true;
            try {
                // Layer 2: TextPaint constructors
                BaseMethodHook textPaintCtorHook = new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (!active || Boolean.TRUE.equals(BYPASS.get())) return;
                        Typeface reg = tfRegular;
                        if (reg == null || !(param.thisObject instanceof TextPaint)) return;
                        TextPaint tp = (TextPaint) param.thisObject;
                        if (tp.getTypeface() == null) {
                            BYPASS.set(Boolean.TRUE);
                            try {
                                tp.setTypeface(reg);
                            } finally {
                                BYPASS.remove();
                            }
                        }
                    }
                };
                for (Constructor<?> ctor : TextPaint.class.getDeclaredConstructors()) {
                    XposedCompat.hookConstructor(ctor, textPaintCtorHook);
                }

                // Layer 3: Paint#setTypeface(Typeface)
                Method setTfPaint = Paint.class.getDeclaredMethod("setTypeface", Typeface.class);
                HMethod.hookMethod(setTfPaint, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!active || Boolean.TRUE.equals(BYPASS.get())) return;
                        if (param.args == null || param.args.length == 0) return;
                        Typeface incoming = (Typeface) param.args[0];
                        if (incoming == null) {
                            if (param.thisObject instanceof TextPaint && tfRegular != null) {
                                param.args[0] = tfRegular;
                            }
                            return;
                        }
                        Integer slot = STOCK_TYPEFACE_SLOTS.get(incoming);
                        if (slot != null) {
                            Typeface replacement = resolveSlotTypeface(slot);
                            if (replacement != null) {
                                param.args[0] = replacement;
                            }
                        }
                    }
                });

                // Layer 4: TextView#setTypeface(Typeface, int)
                Method setTfTv2 = TextView.class.getDeclaredMethod("setTypeface", Typeface.class, int.class);
                HMethod.hookMethod(setTfTv2, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!active || Boolean.TRUE.equals(BYPASS.get())) return;
                        if (param.args == null || param.args.length < 2) return;
                        Typeface incoming = (Typeface) param.args[0];
                        int style = (Integer) param.args[1];

                        // Only intercept null or known stock Typeface instances
                        if (incoming != null && !STOCK_TYPEFACE_SLOTS.containsKey(incoming)) {
                            return;
                        }
                        int baseSlot = incoming != null
                                ? STOCK_TYPEFACE_SLOTS.get(incoming)
                                : CustomFontValidator.SLOT_REGULAR;
                        int targetSlot = combineSlotAndStyle(baseSlot, style);
                        Typeface replacement = resolveSlotTypeface(targetSlot);
                        if (replacement != null) {
                            param.args[0] = replacement;
                            // Prevent double-bolding when returning an already-bold custom typeface
                            if (targetSlot == CustomFontValidator.SLOT_BOLD
                                    || targetSlot == CustomFontValidator.SLOT_ITALIC
                                    || targetSlot == CustomFontValidator.SLOT_BOLD_ITALIC) {
                                param.args[1] = Typeface.NORMAL;
                            }
                        }
                    }
                });
            } catch (Throwable t) {
                frameworkHooksInstalled = false;
                Logger.e(t);
            }
        }
    }

    private static int combineSlotAndStyle(int baseSlot, int style) {
        if (baseSlot == CustomFontValidator.SLOT_MONO) {
            return CustomFontValidator.SLOT_MONO;
        }
        boolean bold = (style & Typeface.BOLD) != 0
                || baseSlot == CustomFontValidator.SLOT_BOLD
                || baseSlot == CustomFontValidator.SLOT_BOLD_ITALIC;
        boolean italic = (style & Typeface.ITALIC) != 0
                || baseSlot == CustomFontValidator.SLOT_ITALIC
                || baseSlot == CustomFontValidator.SLOT_BOLD_ITALIC;
        if (bold && italic) return CustomFontValidator.SLOT_BOLD_ITALIC;
        if (bold) return CustomFontValidator.SLOT_BOLD;
        if (italic) return CustomFontValidator.SLOT_ITALIC;
        return CustomFontValidator.SLOT_REGULAR;
    }

    // -------------------------------------------------------------------------
    // Layer 1: Telegram AndroidUtilities font hooks (21/21 clients)
    // -------------------------------------------------------------------------

    private static void installTelegramFontHooks() {
        if (telegramHooksInstalled) return;
        synchronized (LOCK) {
            if (telegramHooksInstalled) return;
            Class<?> auCls = ClassLoad.getClass(ClassNames.ANDROID_UTILITIES, Utils.classLoader, false);
            if (auCls == null) return;
            telegramHooksInstalled = true;
            try {
                String boldName = Obfuscate.getMethodName("AndroidUtilities", "bold");
                if (boldName != null && !boldName.isEmpty()) {
                    Method boldM = ReflectHelper.findMethodExactIfExists(auCls, boldName);
                    if (boldM != null) {
                        HMethod.hookMethod(boldM, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (!active || Boolean.TRUE.equals(BYPASS.get())) return;
                                Typeface rep = resolveSlotTypeface(CustomFontValidator.SLOT_BOLD);
                                if (rep != null) param.setResult(rep);
                            }
                        });
                    }
                }

                String regName = Obfuscate.getMethodName("AndroidUtilities", "regular");
                if (regName != null && !regName.isEmpty() && !"regular".equals(regName)) {
                    Method regM = ReflectHelper.findMethodExactIfExists(auCls, regName);
                    if (regM != null) {
                        HMethod.hookMethod(regM, new BaseMethodHook() {
                            @Override
                            protected void beforeMethod(MethodHookParam param) {
                                if (!active || Boolean.TRUE.equals(BYPASS.get())) return;
                                Typeface rep = resolveSlotTypeface(CustomFontValidator.SLOT_REGULAR);
                                if (rep != null) param.setResult(rep);
                            }
                        });
                    }
                }

                BaseMethodHook getTfHook = new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        if (!active || Boolean.TRUE.equals(BYPASS.get())) return;
                        if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof String)) {
                            return;
                        }
                        String assetPath = (String) param.args[0];
                        int slot = CustomFontValidator.classifyAssetSlot(assetPath);
                        if (slot == CustomFontValidator.SLOT_NONE) return;
                        Typeface rep = resolveSlotTypeface(slot);
                        if (rep != null) {
                            param.setResult(rep);
                        }
                    }
                };

                String tf1Name = Obfuscate.getMethodName("AndroidUtilities", "getTypeface");
                if (tf1Name != null && !tf1Name.isEmpty()) {
                    Method tf1 = ReflectHelper.findMethodExactIfExists(auCls, tf1Name, String.class);
                    if (tf1 != null) HMethod.hookMethod(tf1, getTfHook);
                }

                String tf2Name = Obfuscate.getMethodName("AndroidUtilities", "getTypeface2");
                if (tf2Name != null && !tf2Name.isEmpty() && !"getTypeface2".equals(tf2Name)) {
                    Method tf2 = ReflectHelper.findMethodExactIfExists(auCls, tf2Name, String.class, boolean.class);
                    if (tf2 != null) HMethod.hookMethod(tf2, getTfHook);
                }
            } catch (Throwable t) {
                telegramHooksInstalled = false;
                Logger.e(t);
            }
        }
    }

    private static void clearTelegramTypefaceCache() {
        try {
            Class<?> auCls = ClassLoad.getClass(ClassNames.ANDROID_UTILITIES, Utils.classLoader, false);
            if (auCls == null) return;
            String cacheName = Obfuscate.getFieldName("AndroidUtilities", "typefaceCache");
            Field cf = ReflectHelper.findFieldIfExists(auCls, cacheName);
            if (cf != null) {
                cf.setAccessible(true);
                Object mapObj = cf.get(null);
                if (mapObj instanceof Map<?, ?>) {
                    synchronized (mapObj) {
                        ((Map<?, ?>) mapObj).clear();
                    }
                }
            }
            String medName = Obfuscate.getFieldName("AndroidUtilities", "mediumTypeface");
            Field mf = ReflectHelper.findFieldIfExists(auCls, medName);
            if (mf != null && mf.getType() == Typeface.class) {
                mf.setAccessible(true);
                mf.set(null, null);
            }
        } catch (Throwable ignored) {}
    }

    private static void sweepThemeTextPaints() {
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null || tfRegular == null) return;
            for (Field f : themeCls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(null);
                    if (val instanceof TextPaint) {
                        applyToTextPaint((TextPaint) val);
                    } else if (val instanceof TextPaint[]) {
                        for (TextPaint tp : (TextPaint[]) val) {
                            if (tp != null) applyToTextPaint(tp);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    private static void restoreThemeTextPaints() {
        runWithoutOverride(() -> {
            java.util.List<Map.Entry<TextPaint, Object>> snapshot;
            synchronized (SWEPT_ORIGINAL_TYPEFACES) {
                if (SWEPT_ORIGINAL_TYPEFACES.isEmpty()) return;
                snapshot = new java.util.ArrayList<>(SWEPT_ORIGINAL_TYPEFACES.entrySet());
                SWEPT_ORIGINAL_TYPEFACES.clear();
            }
            for (Map.Entry<TextPaint, Object> entry : snapshot) {
                TextPaint tp = entry.getKey();
                if (tp == null) continue;
                Object orig = entry.getValue();
                try {
                    tp.setTypeface(orig == NULL_TYPEFACE_SENTINEL ? null : (Typeface) orig);
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void applyToTextPaint(TextPaint tp) {
        Typeface cur = tp.getTypeface();
        Typeface target = null;
        if (cur == null) {
            target = tfRegular;
        } else {
            Integer slot = STOCK_TYPEFACE_SLOTS.get(cur);
            if (slot != null) {
                target = resolveSlotTypeface(slot);
            } else if (cur.isBold() && cur.isItalic()) {
                target = resolveSlotTypeface(CustomFontValidator.SLOT_BOLD_ITALIC);
            } else if (cur.isBold()) {
                target = resolveSlotTypeface(CustomFontValidator.SLOT_BOLD);
            } else if (cur.isItalic()) {
                target = resolveSlotTypeface(CustomFontValidator.SLOT_ITALIC);
            }
        }
        if (target != null) {
            synchronized (SWEPT_ORIGINAL_TYPEFACES) {
                if (!SWEPT_ORIGINAL_TYPEFACES.containsKey(tp)) {
                    SWEPT_ORIGINAL_TYPEFACES.put(tp, cur != null ? cur : NULL_TYPEFACE_SENTINEL);
                }
            }
            BYPASS.set(Boolean.TRUE);
            try {
                tp.setTypeface(target);
            } finally {
                BYPASS.remove();
            }
        }
    }
}
