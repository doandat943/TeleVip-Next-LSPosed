package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.messenger.LocaleController;
import com.magiii.televipnext.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;

/**
 * Chat mute safety hooks:
 * <ul>
 *     <li><b>Mute / Unmute Lock (FR-059)</b>: intercepts {@code NotificationsController#muteDialog}
 *         and {@code muteUntil} toggles for groups/channels to ask for confirmation before changing
 *         mute state.</li>
 *     <li><b>Hide Bottom Mute/Unmute Bar (FR-060)</b>: hides the bottom overlay bar in channels and
 *         groups when it displays a Mute/Unmute action, keeping Join/Start/Unblock bars intact.</li>
 * </ul>
 */
public final class ChatMuteGuardHooks {

    private static final ThreadLocal<Boolean> BYPASS_MUTE_LOCK = new ThreadLocal<>();
    private static volatile boolean initialized = false;

    private static final String[] MUTE_LOCALE_KEYS = {
            "ChannelMute",
            "ChannelUnmute",
            "ChannelMuteNotifications",
            "ChannelUnmuteNotifications",
            "MuteNotifications",
            "UnmuteNotifications"
    };

    private ChatMuteGuardHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            hookMuteLock();
            hookBottomMuteBar();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static boolean isLockMuteEnabled() {
        return ConfigManager.lockMuteToggle != null && ConfigManager.lockMuteToggle.isEnable();
    }

    public static boolean isHideBottomMuteBarEnabled() {
        return ConfigManager.hideBottomMuteBar != null && ConfigManager.hideBottomMuteBar.isEnable();
    }

    /** Strips Object Replacement Characters and normalizes whitespace/case for bottom overlay labels. */
    static String normalizeOverlayLabel(CharSequence text) {
        if (text == null) return "";
        String raw = text.toString().replace('\uFFFC', ' ').trim();
        if (raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length());
        boolean prevSpace = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!prevSpace) {
                    sb.append(' ');
                    prevSpace = true;
                }
            } else {
                sb.append(c);
                prevSpace = false;
            }
        }
        return sb.toString().trim().toLowerCase(Locale.ROOT);
    }

    /** Pure-Java classifier identifying Mute/Unmute button labels across major languages. */
    public static boolean isMuteBarLabel(CharSequence text) {
        String s = normalizeOverlayLabel(text);
        if (s.isEmpty() || s.length() > 36) return false;
        return s.equals("mute") || s.equals("unmute")
                || s.equals("mute notifications") || s.equals("unmute notifications")
                || s.equals("tắt tiếng") || s.equals("bật tiếng")
                || s.equals("tắt thông báo") || s.equals("bật thông báo")
                || s.equals("выключить звук") || s.equals("включить звук")
                || s.equals("без звука") || s.equals("со звуком")
                || s.equals("静音") || s.equals("取消静音") || s.equals("開啟通知") || s.equals("關閉通知")
                || s.equals("ミュート") || s.equals("ミュート解除")
                || s.equals("silenciar") || s.equals("activar sonido")
                || s.equals("stummschalten") || s.equals("ton an");
    }

    /** Pure-Java helper matching a candidate label against live localized mute strings. */
    public static boolean matchesLocalizedMuteLabel(CharSequence candidate, String... localizedTargets) {
        String normCandidate = normalizeOverlayLabel(candidate);
        if (normCandidate.isEmpty() || normCandidate.length() > 48 || localizedTargets == null) {
            return false;
        }
        for (String target : localizedTargets) {
            String normTarget = normalizeOverlayLabel(target);
            if (!normTarget.isEmpty() && normCandidate.equals(normTarget)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMuteBarLabelForContext(Context ctx, CharSequence text) {
        if (isMuteBarLabel(text)) return true;
        String normCandidate = normalizeOverlayLabel(text);
        if (normCandidate.isEmpty() || normCandidate.length() > 48 || ctx == null) {
            return false;
        }
        for (String key : MUTE_LOCALE_KEYS) {
            String localized = LocaleController.getString(ctx, key);
            if (matchesLocalizedMuteLabel(normCandidate, localized)) {
                return true;
            }
        }
        return false;
    }

    private static void hookMuteLock() {
        Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATIONS_CONTROLLER, Utils.classLoader, false);
        if (ncCls == null) return;
        String muteDialogMapped = Obfuscate.getMethodName("NotificationsController", "muteDialog");
        String muteUntilMapped = Obfuscate.getMethodName("NotificationsController", "muteUntil");
        for (Method m : ncCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            String n = m.getName();
            Class<?>[] pt = m.getParameterTypes();
            boolean isMuteMethod = "muteDialog".equals(n)
                    || "muteUntil".equals(n)
                    || (muteDialogMapped != null && muteDialogMapped.equals(n) && pt.length >= 2 && pt[0] == long.class)
                    || (muteUntilMapped != null && muteUntilMapped.equals(n) && pt.length >= 2 && pt[0] == long.class)
                    || (n.toLowerCase(Locale.ROOT).contains("mute")
                        && pt.length >= 2 && pt[0] == long.class);
            if (!isMuteMethod) continue;

            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (!isLockMuteEnabled()) return;
                    if (Boolean.TRUE.equals(BYPASS_MUTE_LOCK.get())) return;
                    if (param.args == null || param.args.length < 2 || !(param.args[0] instanceof Long)) return;
                    long dialogId = (Long) param.args[0];
                    // Guard groups & channels (negative dialogIds) where accidental unmute is painful
                    if (dialogId >= 0L) return;

                    Activity act = Utils.getCurrentActivity();
                    if (act == null || act.isFinishing()) return;

                    param.setResult(null);
                    final Object target = param.thisObject;
                    final Object[] clonedArgs = param.args.clone();
                    final Method methodRef = m;
                    String title = LocalDialogCatalog.resolvePeerTitle(dialogId);
                    String msg = title != null && !title.isEmpty()
                            ? String.format(Locale.getDefault(), Translator.get(Keys.LockMuteConfirmMsg), title)
                            : Translator.get(Keys.LockMuteConfirmGeneric);

                    act.runOnUiThread(() -> {
                        try {
                            new UiDialog.Builder(act)
                                    .setTitle(Translator.get(Keys.LockMuteToggle))
                                    .setMessage(msg)
                                    .setPositiveButton(Translator.get(Keys.Done), () -> {
                                        BYPASS_MUTE_LOCK.set(Boolean.TRUE);
                                        try {
                                            methodRef.setAccessible(true);
                                            methodRef.invoke(target, clonedArgs);
                                        } catch (Throwable t) {
                                            Logger.e(t);
                                        } finally {
                                            BYPASS_MUTE_LOCK.remove();
                                        }
                                    })
                                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                                    .show();
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    });
                }
            });
        }
    }

    private static void hookBottomMuteBar() {
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return;

        // Hook ChatActivity#updateBottomOverlay(boolean) (or 0-arg fallback) plus createView
        String mappedUpdateOverlay = Obfuscate.getMethodName("ChatActivity", "updateBottomOverlay");
        Method updateMethod = findUpdateBottomOverlayMethod(chatCls, mappedUpdateOverlay);
        if (updateMethod != null) {
            HMethod.hookMethod(updateMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isHideBottomMuteBarEnabled()) return;
                    applyBottomMuteBarHide(param.thisObject);
                }
            });
        }

        String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
        Method createView = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
        if (createView != null) {
            HMethod.hookMethod(createView, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    if (!isHideBottomMuteBarEnabled()) return;
                    if (param.getResult() instanceof View) {
                        View root = (View) param.getResult();
                        root.post(() -> applyBottomMuteBarHide(param.thisObject));
                    }
                }
            });
        }
    }

    static Method findUpdateBottomOverlayMethod(Class<?> chatCls, String mappedName) {
        if (chatCls == null) return null;
        for (String name : new String[]{mappedName, "updateBottomOverlay"}) {
            if (name == null || name.isEmpty()) continue;
            Method m1 = ReflectHelper.findMethodInHierarchy(chatCls, name, boolean.class);
            if (m1 != null) return m1;
            Method m0 = ReflectHelper.findMethodInHierarchy(chatCls, name);
            if (m0 != null) return m0;
        }
        return null;
    }

    private static void applyBottomMuteBarHide(Object chatActivity) {
        if (chatActivity == null) return;
        try {
            Context ctx = Utils.getCurrentActivity();
            View overlayView = resolveFieldView(chatActivity,
                    Obfuscate.getFieldName("ChatActivity", "bottomOverlay"),
                    "bottomOverlay", "bottomOverlayChat");
            View overlayTextView = resolveFieldView(chatActivity,
                    Obfuscate.getFieldName("ChatActivity", "bottomOverlayChatText"),
                    "bottomOverlayChatText");

            if (ctx == null) {
                if (overlayView != null) ctx = overlayView.getContext();
                else if (overlayTextView != null) ctx = overlayTextView.getContext();
            }

            if (overlayTextView != null) {
                CharSequence label = extractViewText(overlayTextView);
                if (isMuteBarLabelForContext(ctx, label)) {
                    if (overlayView != null) {
                        overlayView.setVisibility(View.GONE);
                        return;
                    }
                    if (overlayTextView.getParent() instanceof View) {
                        ((View) overlayTextView.getParent()).setVisibility(View.GONE);
                        return;
                    }
                }
            }

            if (overlayView != null && containsMuteLabel(ctx, overlayView)) {
                overlayView.setVisibility(View.GONE);
                return;
            }

            // Last-resort scan for small visible bottom-bar containers when overlay field is unresolved
            for (Field f : chatActivity.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!ViewGroup.class.isAssignableFrom(f.getType())) continue;
                f.setAccessible(true);
                Object obj = f.get(chatActivity);
                if (!(obj instanceof ViewGroup)) continue;
                ViewGroup vg = (ViewGroup) obj;
                if (vg.getVisibility() != View.VISIBLE) continue;
                if (vg.getChildCount() >= 1 && vg.getChildCount() <= 4 && containsMuteLabel(ctx, vg)) {
                    vg.setVisibility(View.GONE);
                    return;
                }
            }
        } catch (Throwable ignored) {}
    }

    private static View resolveFieldView(Object target, String... fieldNames) {
        if (target == null || fieldNames == null) return null;
        for (String fname : fieldNames) {
            if (fname == null || fname.isEmpty()) continue;
            Field f = ReflectHelper.findFieldIfExists(target.getClass(), fname);
            if (f != null) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(target);
                    if (v instanceof View) return (View) v;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static CharSequence extractViewText(View view) {
        if (view == null) return null;
        if (view instanceof TextView) {
            return ((TextView) view).getText();
        }
        CharSequence cd = view.getContentDescription();
        if (cd != null && cd.length() > 0) {
            return cd;
        }
        try {
            Method getTextM = ReflectHelper.findMethodInHierarchy(view.getClass(), "getText");
            if (getTextM != null && CharSequence.class.isAssignableFrom(getTextM.getReturnType())) {
                Object res = getTextM.invoke(view);
                if (res instanceof CharSequence && ((CharSequence) res).length() > 0) {
                    return (CharSequence) res;
                }
            }
        } catch (Throwable ignored) {}
        for (Class<?> c = view.getClass(); c != null && c != View.class && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (CharSequence.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(view);
                        if (v instanceof CharSequence && ((CharSequence) v).length() > 0) {
                            return (CharSequence) v;
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static boolean containsMuteLabel(Context ctx, View view) {
        if (view == null) return false;
        CharSequence text = extractViewText(view);
        if (isMuteBarLabelForContext(ctx, text)) {
            return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) view;
            for (int i = 0; i < vg.getChildCount(); i++) {
                if (containsMuteLabel(ctx, vg.getChildAt(i))) return true;
            }
        }
        return false;
    }
}
