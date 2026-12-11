package com.magiii.televipnext.features.login;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.application.ApplicationLoaderHook;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Provides SMS-Fee bypass controls directly on Telegram's login and SMS-fee screens:
 * <ol>
 *   <li>One-tap {@code Log in by QR Code} sheet ({@link QrLoginSheet}).</li>
 *   <li>Fixed {@code Web v12 Compatibility Mode} toggle that spoofs {@code ConnectionsManager.native_init}
 *       for logged-out slots and automatically restores native Web v13 once login succeeds.</li>
 * </ol>
 */
public final class LoginCompatHooks {

    private static final int TAG_BYPASS_CARD = 0x54564C47;
    private static final int MAX_TELEGRAM_ACCOUNTS = 4;
    private static volatile Handler mainHandler;

    private static volatile boolean nativeInitHookInstalled = false;
    private static volatile boolean uiHooksInstalled = false;

    private LoginCompatHooks() {}

    /**
     * Installs early {@code ConnectionsManager.native_init} hook during {@code Application.onCreate}
     * whenever the user has enabled Web v12 Compatibility Mode.
     */
    public static void initEarly(Application app) {
        if (app == null || nativeInitHookInstalled) return;
        if (!LoginCompatStore.isV12CompatEnabled(app)) return;

        ClassLoader cl = Utils.classLoader != null ? Utils.classLoader : app.getClassLoader();
        Class<?> cmCls = ReflectHelper.findClassIfExists(ClassNames.CONNECTIONS_MANAGER, cl);
        if (cmCls == null) return;

        nativeInitHookInstalled = true;
        BaseMethodHook nativeInitHook = new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                boolean enabled = LoginCompatStore.isV12CompatEnabled(app);
                if (maybeApplyV12CompatToNativeInit(param.args, enabled)) {
                    Logger.l("LoginCompat: applied Web v12 profile to native_init (account="
                            + param.args[0] + ", version=" + LoginCompatStore.V12_VERSION_CODE
                            + ", layer=" + LoginCompatStore.V12_LAYER + ")");
                }
            }
        };
        for (Method m : cmCls.getDeclaredMethods()) {
            if ("native_init".equals(m.getName())) {
                HMethod.hookMethod(m, nativeInitHook);
            }
        }
    }

    /**
     * Mutates {@code ConnectionsManager.native_init} arguments to Web v12 only for logged-out slots
     * ({@code userId == 0L}) while compatibility mode is enabled.
     */
    static boolean maybeApplyV12CompatToNativeInit(Object[] args, boolean enabled) {
        if (!enabled || args == null || args.length < 17) return false;
        if (!(args[1] instanceof Integer) || !(args[2] instanceof Integer)) return false;
        if (!(args[6] instanceof String) || !(args[16] instanceof Long)) return false;

        long userId = (Long) args[16];
        if (userId != 0L) {
            return false;
        }
        args[1] = LoginCompatStore.V12_VERSION_CODE;
        args[2] = LoginCompatStore.V12_LAYER;
        args[6] = LoginCompatStore.V12_APP_VERSION;
        return true;
    }

    /**
     * Installs UI hooks on {@code LoginActivity}, {@code PhoneView}, and {@code LoginPayView}.
     */
    public static void init() {
        if (uiHooksInstalled) return;
        uiHooksInstalled = true;

        try {
            hookLoginViews();
            hookLoginLifecycle();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    /**
     * If the user toggled Web v12 mode from an Add-Account flow and restarted, reopens {@code LoginActivity}.
     */
    public static void onLaunchActivityResumed(Activity act) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        if (!LoginCompatStore.consumePendingReopenLogin(act)) return;

        getMainHandler().postDelayed(() -> {
            if (act.isFinishing() || act.isDestroyed()) return;
            try {
                if (LoginCredentials.collectActiveUserIds().isEmpty()) {
                    return; // LaunchActivity already displays LoginActivity when 0 accounts are signed in.
                }
                int slot = findFirstLoggedOutAccountSlot();
                if (slot < 0) return;

                Class<?> loginCls = ClassLoad.getClass(ClassNames.LOGIN_ACTIVITY, Utils.classLoader, false);
                if (loginCls == null) return;

                Object fragment = instantiateLoginActivity(loginCls, slot);
                if (fragment != null) {
                    NativeFeatureNavigator.presentFragment(act, fragment, false, false);
                }
            } catch (Throwable t) {
                Logger.e(t);
            }
        }, 420L);
    }

    private static void hookLoginViews() {
        Class<?> loginCls = ClassLoad.getClass(ClassNames.LOGIN_ACTIVITY, Utils.classLoader, false);

        Class<?> phoneViewCls = ClassLoad.getClass(ClassNames.LOGIN_PHONE_VIEW, Utils.classLoader, false);
        if (phoneViewCls != null) {
            hookSlideViewConstructors(phoneViewCls, loginCls, false);
        }

        Class<?> payViewCls = ClassLoad.getClass(ClassNames.LOGIN_PAY_VIEW, Utils.classLoader, false);
        if (payViewCls != null) {
            hookSlideViewConstructors(payViewCls, loginCls, true);
            String setParamsName = Obfuscate.getMethodName("LoginPayView", "setParams");
            for (Method m : payViewCls.getDeclaredMethods()) {
                if ((setParamsName != null && setParamsName.equals(m.getName()))
                        || "setParams".equals(m.getName())) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            if (param.thisObject instanceof LinearLayout) {
                                ensureCardOrderedLast((LinearLayout) param.thisObject);
                            }
                        }
                    });
                }
            }
        }
    }

    private static void hookSlideViewConstructors(Class<?> viewCls, Class<?> loginCls, boolean isPayView) {
        BaseMethodHook hook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof LinearLayout)) return;
                LinearLayout container = (LinearLayout) param.thisObject;
                Object loginAct = resolveLoginActivityFromCtor(param.thisObject, param.args, loginCls);
                if (loginAct != null) {
                    attachOrUpdateBypassCard(container, loginAct, isPayView);
                }
            }
        };
        for (Constructor<?> ctor : viewCls.getDeclaredConstructors()) {
            XposedCompat.hookConstructor(ctor, hook);
        }
    }

    private static void hookLoginLifecycle() {
        Class<?> loginCls = ClassLoad.getClass(ClassNames.LOGIN_ACTIVITY, Utils.classLoader, false);
        if (loginCls == null) return;

        String onDestroy = Obfuscate.getMethodName("BaseFragment", "onFragmentDestroy");
        if (onDestroy != null) {
            HMethod.hookMethod(loginCls, onDestroy, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    QrLoginSheet.onHostPausedOrDestroyed();
                }
            });
        }

        String onAuthSuccess = Obfuscate.getMethodName("LoginActivity", "onAuthSuccess");
        BaseMethodHook authHook = new BaseMethodHook() {
            @Override
            protected void afterMethod(MethodHookParam param) {
                handleAuthSuccess(param.thisObject);
            }
        };
        boolean hookedAuth = false;
        if (onAuthSuccess != null) {
            for (Method m : loginCls.getDeclaredMethods()) {
                if (onAuthSuccess.equals(m.getName()) && m.getParameterCount() == 2) {
                    HMethod.hookMethod(m, authHook);
                    hookedAuth = true;
                }
            }
        }
        if (!hookedAuth && !"onAuthSuccess".equals(onAuthSuccess)) {
            for (Method m : loginCls.getDeclaredMethods()) {
                if ("onAuthSuccess".equals(m.getName()) && m.getParameterCount() == 2) {
                    HMethod.hookMethod(m, authHook);
                }
            }
        }
    }

    private static void handleAuthSuccess(Object loginActivity) {
        QrLoginSheet.onHostPausedOrDestroyed();

        Activity act = resolveParentActivity(loginActivity);
        Context ctx = act != null ? act : ApplicationLoaderHook.peekApplicationContext();
        if (!LoginCompatStore.isV12CompatEnabled(ctx)) return;

        // Immediately clear Web v12 mode so subsequent sessions/restarts run native Web v13.
        LoginCompatStore.setV12CompatEnabled(ctx, false);
        LoginCompatStore.setPendingReopenLogin(ctx, false);
        Logger.l("LoginCompat: cleared Web v12 mode after onAuthSuccess");

        getMainHandler().postDelayed(() -> {
            Activity targetAct = resolveParentActivity(loginActivity);
            if (targetAct == null || targetAct.isFinishing() || targetAct.isDestroyed()) {
                targetAct = Utils.getCurrentActivity();
            }
            if (targetAct == null || targetAct.isFinishing() || targetAct.isDestroyed()) return;

            final Activity dialogAct = targetAct;
            new UiDialog.Builder(dialogAct)
                    .setTitle(Translator.get(Keys.LoginV12RestartPromptTitle))
                    .setMessage(Translator.get(Keys.LoginV12PostLoginRestartMsg))
                    .setCancelable(true)
                    .setPositiveButton(Translator.get(Keys.LoginV12RestartNow),
                            () -> RestartTrampolineActivity.restartHost(dialogAct))
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        }, 650L);
    }

    private static void attachOrUpdateBypassCard(
            LinearLayout container, Object loginActivity, boolean isPayView) {
        Context ctx = container.getContext();
        if (ctx == null) return;
        if (container.findViewWithTag(TAG_BYPASS_CARD) != null) return;

        boolean light = Theme.isLight();
        UiDesign.Palette p = UiDesign.Palette.of(light);
        float density = ctx.getResources().getDisplayMetrics().density;
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        boolean v12Enabled = LoginCompatStore.isV12CompatEnabled(ctx);

        LinearLayout card = new LinearLayout(ctx);
        card.setTag(TAG_BYPASS_CARD);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, dp(density, 16f)));
        int padH = dp(density, 14f);
        int padV = dp(density, isPayView ? 12f : 10f);
        card.setPadding(padH, padV, padH, padV);

        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        int sideMargin = dp(density, isPayView ? 16f : 4f);
        cardLp.setMargins(sideMargin, dp(density, isPayView ? 18f : 10f), sideMargin, dp(density, 20f));
        card.setLayoutParams(cardLp);

        // Header row: "Alternative Login" + optional "Web v12" active pill
        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(headerRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView headerTitle = new TextView(ctx);
        headerTitle.setText(Translator.get(Keys.LoginBypassTitle));
        headerTitle.setTextColor(p.accentBlue);
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        headerTitle.setTypeface(mediumTf);
        LinearLayout.LayoutParams headerTitleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headerRow.addView(headerTitle, headerTitleLp);

        if (v12Enabled) {
            TextView badge = new TextView(ctx);
            badge.setText(Translator.get(Keys.LoginV12BadgeActive));
            badge.setTextColor(p.nativeChipOnText);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            badge.setTypeface(mediumTf);
            badge.setPadding(dp(density, 8f), dp(density, 3f), dp(density, 8f), dp(density, 3f));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(p.nativeChipOnBg);
            badgeBg.setStroke(Math.max(1, dp(density, 1f)), p.nativeChipOnBorder);
            badgeBg.setCornerRadius(dp(density, 10f));
            badge.setBackground(badgeBg);
            headerRow.addView(badge);
        }

        if (isPayView) {
            TextView hintTv = new TextView(ctx);
            hintTv.setText(Translator.get(Keys.LoginSmsFeeBypassHint));
            hintTv.setTextColor(p.textSecondary);
            hintTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            hintTv.setLineSpacing(dp(density, 2f), 1.0f);
            LinearLayout.LayoutParams hintLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hintLp.topMargin = dp(density, 6f);
            card.addView(hintTv, hintLp);
        }

        // Action 1: Log in by QR Code
        LinearLayout qrBtn = new LinearLayout(ctx);
        qrBtn.setOrientation(LinearLayout.HORIZONTAL);
        qrBtn.setGravity(Gravity.CENTER);
        qrBtn.setPadding(dp(density, 14f), dp(density, 11f), dp(density, 14f), dp(density, 11f));
        if (isPayView) {
            qrBtn.setBackground(UiDesign.createPrimaryButtonDrawable(p, dp(density, 12f)));
        } else {
            GradientDrawable softBtn = new GradientDrawable();
            softBtn.setColor(p.accentSoft);
            softBtn.setStroke(Math.max(1, dp(density, 1f)), p.nativeChipOnBorder);
            softBtn.setCornerRadius(dp(density, 12f));
            qrBtn.setBackground(softBtn);
        }
        UiDesign.attachPressScale(qrBtn);

        int qrTint = isPayView ? Color.WHITE : p.accentBlue;
        ImageView qrIcon = new ImageView(ctx);
        qrIcon.setImageDrawable(new QrMiniIconDrawable(qrTint));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(density, 18f), dp(density, 18f));
        iconLp.setMarginEnd(dp(density, 8f));
        qrBtn.addView(qrIcon, iconLp);

        TextView qrLabel = new TextView(ctx);
        qrLabel.setText(Translator.get(Keys.LoginQrButton));
        qrLabel.setTextColor(qrTint);
        qrLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        qrLabel.setTypeface(mediumTf);
        qrBtn.addView(qrLabel);

        qrBtn.setOnClickListener(v -> {
            Activity act = resolveParentActivity(loginActivity);
            if (act == null) act = unwrapActivity(ctx);
            if (act == null) act = Utils.getCurrentActivity();
            int account = resolveAccount(loginActivity);
            if (act != null) {
                QrLoginSheet.show(act, loginActivity, account);
            }
        });

        LinearLayout.LayoutParams qrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qrLp.topMargin = dp(density, isPayView ? 10f : 8f);
        card.addView(qrBtn, qrLp);

        // Subtle divider
        View divider = new View(ctx);
        divider.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(density, 0.7f)));
        divLp.topMargin = dp(density, isPayView ? 12f : 9f);
        divLp.bottomMargin = dp(density, isPayView ? 10f : 8f);
        card.addView(divider, divLp);

        // Action 2: Web v12 Compatibility Mode toggle row
        LinearLayout v12Row = new LinearLayout(ctx);
        v12Row.setOrientation(LinearLayout.HORIZONTAL);
        v12Row.setGravity(Gravity.CENTER_VERTICAL);
        v12Row.setPadding(dp(density, 2f), dp(density, 2f), dp(density, 2f), dp(density, 2f));
        UiDesign.attachPressScale(v12Row);

        LinearLayout v12TextCol = new LinearLayout(ctx);
        v12TextCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMarginEnd(dp(density, 12f));
        v12Row.addView(v12TextCol, colLp);

        TextView v12Title = new TextView(ctx);
        v12Title.setText(Translator.get(Keys.LoginV12CompatTitle));
        v12Title.setTextColor(p.textPrimary);
        v12Title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        v12Title.setTypeface(mediumTf);
        v12TextCol.addView(v12Title);

        TextView v12Desc = new TextView(ctx);
        v12Desc.setText(Translator.get(v12Enabled ? Keys.LoginV12CompatDescOn : Keys.LoginV12CompatDescOff));
        v12Desc.setTextColor(p.textSecondary);
        v12Desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        v12Desc.setLineSpacing(dp(density, 1.5f), 1.0f);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(density, 2f);
        v12TextCol.addView(v12Desc, descLp);

        UiDesign.PillSwitchView pillSwitch = new UiDesign.PillSwitchView(ctx, v12Enabled, p);
        pillSwitch.setClickable(false);
        pillSwitch.setFocusable(false);
        v12Row.addView(pillSwitch);

        v12Row.setOnClickListener(v -> promptToggleV12Compat(ctx, loginActivity));
        card.addView(v12Row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        container.addView(card);
    }

    private static void ensureCardOrderedLast(LinearLayout container) {
        View card = container.findViewWithTag(TAG_BYPASS_CARD);
        if (card == null) return;
        int count = container.getChildCount();
        if (count > 1 && container.getChildAt(count - 1) != card) {
            container.removeView(card);
            container.addView(card);
        }
    }

    private static void promptToggleV12Compat(Context ctx, Object loginActivity) {
        Activity act = resolveParentActivity(loginActivity);
        if (act == null) act = unwrapActivity(ctx);
        if (act == null) act = Utils.getCurrentActivity();
        if (act == null || act.isFinishing() || act.isDestroyed()) return;

        final Activity dialogAct = act;
        final boolean targetEnable = !LoginCompatStore.isV12CompatEnabled(ctx);
        new UiDialog.Builder(dialogAct)
                .setTitle(Translator.get(Keys.LoginV12RestartPromptTitle))
                .setMessage(Translator.get(targetEnable
                        ? Keys.LoginV12RestartEnableMsg
                        : Keys.LoginV12RestartDisableMsg))
                .setCancelable(true)
                .setPositiveButton(Translator.get(Keys.LoginV12RestartNow), () -> {
                    LoginCompatStore.setV12CompatEnabled(dialogAct, targetEnable);
                    boolean hasActivated = !LoginCredentials.collectActiveUserIds().isEmpty();
                    LoginCompatStore.setPendingReopenLogin(dialogAct, hasActivated);
                    RestartTrampolineActivity.restartHost(dialogAct);
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private static Object resolveLoginActivityFromCtor(
            Object viewInstance, Object[] args, Class<?> loginCls) {
        if (args != null) {
            for (Object a : args) {
                if (a != null && (loginCls == null || loginCls.isInstance(a))) {
                    if (loginCls != null || a.getClass().getName().contains("LoginActivity")) {
                        return a;
                    }
                }
            }
        }
        if (loginCls == null) return null;
        for (Field f : viewInstance.getClass().getDeclaredFields()) {
            if (loginCls.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    return f.get(viewInstance);
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static Activity resolveParentActivity(Object loginActivity) {
        if (loginActivity == null) return null;
        try {
            String mapped = Obfuscate.getMethodName("BaseFragment", "getParentActivity");
            Object res = mapped != null
                    ? ReflectHelper.callMethod(loginActivity, mapped)
                    : ReflectHelper.callMethod(loginActivity, "getParentActivity");
            if (res instanceof Activity) return (Activity) res;
        } catch (Throwable ignored) {
        }
        try {
            Object res = ReflectHelper.callMethod(loginActivity, "getParentActivity");
            if (res instanceof Activity) return (Activity) res;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Activity unwrapActivity(Context ctx) {
        Context cur = ctx;
        while (cur instanceof ContextWrapper) {
            if (cur instanceof Activity) return (Activity) cur;
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    private static int resolveAccount(Object loginActivity) {
        if (loginActivity == null) return 0;
        try {
            String field = Obfuscate.getFieldName("BaseFragment", "currentAccount");
            if (field != null) {
                return ReflectHelper.getIntField(loginActivity, field);
            }
        } catch (Throwable ignored) {
        }
        try {
            return ReflectHelper.getIntField(loginActivity, "currentAccount");
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int findFirstLoggedOutAccountSlot() {
        for (int i = 0; i < MAX_TELEGRAM_ACCOUNTS; i++) {
            try {
                UserConfig uc = UserConfig.getInstance(i);
                if (uc.get_UserConfig() != null && uc.getClientUserId() == 0L) {
                    return i;
                }
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    private static Object instantiateLoginActivity(Class<?> loginCls, int accountSlot) {
        try {
            Constructor<?> cInt = loginCls.getDeclaredConstructor(int.class);
            cInt.setAccessible(true);
            return cInt.newInstance(accountSlot);
        } catch (Throwable ignored) {
        }
        try {
            Constructor<?> cEmpty = loginCls.getDeclaredConstructor();
            cEmpty.setAccessible(true);
            return cEmpty.newInstance();
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    private static Handler getMainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            h = new Handler(Looper.getMainLooper());
            mainHandler = h;
        }
        return h;
    }

    private static int dp(float density, float dpVal) {
        return Math.round(dpVal * density);
    }

    /** Crisp minimal 3-eye QR glyph rendered programmatically without host drawables. */
    private static final class QrMiniIconDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmp = new RectF();

        QrMiniIconDrawable(int color) {
            paint.setColor(color);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height());
            if (s <= 0f) return;
            float ox = b.left + (b.width() - s) * 0.5f;
            float oy = b.top + (b.height() - s) * 0.5f;
            float unit = s / 16f;
            float stroke = unit * 1.8f;

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            // Top-left, top-right, bottom-left finder squares
            drawEye(canvas, ox + unit, oy + unit, unit * 5.2f, unit * 1.2f);
            drawEye(canvas, ox + s - unit - unit * 5.2f, oy + unit, unit * 5.2f, unit * 1.2f);
            drawEye(canvas, ox + unit, oy + s - unit - unit * 5.2f, unit * 5.2f, unit * 1.2f);

            paint.setStyle(Paint.Style.FILL);
            // Bottom-right data modules
            tmp.set(ox + unit * 9.5f, oy + unit * 9.5f, ox + unit * 11.7f, oy + unit * 11.7f);
            canvas.drawRoundRect(tmp, unit * 0.4f, unit * 0.4f, paint);
            tmp.set(ox + unit * 12.6f, oy + unit * 9.5f, ox + unit * 14.8f, oy + unit * 11.7f);
            canvas.drawRoundRect(tmp, unit * 0.4f, unit * 0.4f, paint);
            tmp.set(ox + unit * 12.6f, oy + unit * 12.6f, ox + unit * 14.8f, oy + unit * 14.8f);
            canvas.drawRoundRect(tmp, unit * 0.4f, unit * 0.4f, paint);
            tmp.set(ox + unit * 9.5f, oy + unit * 12.6f, ox + unit * 11.7f, oy + unit * 14.8f);
            canvas.drawRoundRect(tmp, unit * 0.4f, unit * 0.4f, paint);
        }

        private void drawEye(Canvas c, float x, float y, float size, float r) {
            tmp.set(x, y, x + size, y + size);
            c.drawRoundRect(tmp, r, r, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
