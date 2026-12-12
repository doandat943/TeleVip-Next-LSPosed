package com.magiii.televipnext.features.login;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.xposed.ReflectHelper;
import com.magiii.televipnext.xposed.XposedCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Interactive QR-Code login bottom sheet built on Telegram's native {@code auth.exportLoginToken}
 * / {@code auth.importLoginToken} RPCs so users blocked by SMS Fee can sign in by scanning from
 * an already authenticated device without needing any third-party servers or manual credentials.
 */
public final class QrLoginSheet {

    // ConnectionsManager flags verified in Telegram's LoginActivityQrView:
    // RequestFlagEnableUnauthorized (8) | RequestFlagFailOnServerErrors (2) |
    // RequestFlagCanCompress (1) | RequestFlagWithoutLogin (16) = 27
    private static final int FLAGS_LOGIN_TOKEN = 27;
    private static final int FLAGS_GET_PASSWORD = 10;
    private static final int LOGIN_PAGE_TWO_STEP = 6;
    private static final int DEFAULT_EXPIRE_FALLBACK_SEC = 25;

    private static final ExecutorService QR_RENDER_EXECUTOR = Executors.newSingleThreadExecutor();
    private static volatile WeakReference<QrLoginSheet> activeSheetRef = new WeakReference<>(null);
    private static volatile boolean updateLoginTokenHookInstalled = false;

    private final Activity activity;
    private final Object loginActivity;
    private final int account;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final UiBottomSheet sheet;
    private final UiDesign.Palette palette;

    private final ImageView qrImageView;
    private final ProgressBar loadingBar;
    private final TextView statusPill;
    private final TextView refreshBtn;

    private Object forkNotifObserver;
    private int forkNotifId = -1;
    private int exportReqId;
    private int importReqId;
    private int passwordReqId;
    private int tokenExpiresAtSec;
    private int generation;
    private boolean exportInFlight;
    private boolean exportRequestedAfterCurrent;
    private boolean closed;
    private String lastEncodedUri;
    private Bitmap lastQrBitmap;

    private Runnable refreshRunnable;
    private Runnable countdownRunnable;

    private QrLoginSheet(Activity activity, Object loginActivity, int account) {
        this.activity = activity;
        this.loginActivity = loginActivity;
        this.account = account;
        boolean light = Theme.isLight();
        this.palette = UiDesign.Palette.of(light);
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        this.sheet = UiBottomSheet.create(
                activity,
                palette,
                mediumTf,
                Translator.get(Keys.LoginQrTitle),
                Translator.get(Keys.LoginQrSubtitle),
                0.88f,
                640);

        int pad16 = dp(16);
        int pad14 = dp(14);
        int qrBoxPx = dp(224);

        // 1. QR Hero Card
        LinearLayout qrCard = new LinearLayout(activity);
        qrCard.setOrientation(LinearLayout.VERTICAL);
        qrCard.setGravity(Gravity.CENTER_HORIZONTAL);
        qrCard.setPadding(pad16, dp(20), pad16, dp(18));
        qrCard.setBackground(UiDesign.createCardDrawable(palette, dp(18)));
        LinearLayout.LayoutParams qrCardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        qrCardLp.bottomMargin = dp(12);
        sheet.content.addView(qrCard, qrCardLp);

        FrameLayout qrFrame = new FrameLayout(activity);
        GradientDrawable qrWhiteBg = new GradientDrawable();
        qrWhiteBg.setColor(Color.WHITE);
        qrWhiteBg.setCornerRadius(dp(18));
        qrWhiteBg.setStroke(Math.max(1, dp(1)), palette.light
                ? Color.argb(24, 15, 23, 42)
                : Color.argb(40, 255, 255, 255));
        qrFrame.setBackground(qrWhiteBg);
        qrFrame.setPadding(dp(10), dp(10), dp(10), dp(10));
        qrFrame.setElevation(dp(2));
        LinearLayout.LayoutParams qrFrameLp = new LinearLayout.LayoutParams(qrBoxPx, qrBoxPx);
        qrFrameLp.bottomMargin = dp(14);
        qrCard.addView(qrFrame, qrFrameLp);

        this.qrImageView = new ImageView(activity);
        this.qrImageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        this.qrImageView.setAlpha(0f);
        qrFrame.addView(this.qrImageView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        this.loadingBar = new ProgressBar(activity);
        this.loadingBar.setIndeterminate(true);
        FrameLayout.LayoutParams progLp = new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER);
        qrFrame.addView(this.loadingBar, progLp);

        this.statusPill = new TextView(activity);
        this.statusPill.setText(Translator.get(Keys.LoginQrLoading));
        this.statusPill.setTextColor(palette.accentBlue);
        this.statusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        this.statusPill.setTypeface(mediumTf);
        this.statusPill.setGravity(Gravity.CENTER);
        this.statusPill.setPadding(dp(14), dp(6), dp(14), dp(6));
        GradientDrawable statusBg = new GradientDrawable();
        statusBg.setColor(palette.accentSoft);
        statusBg.setCornerRadius(dp(20));
        this.statusPill.setBackground(statusBg);
        qrCard.addView(this.statusPill, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 2. Instructions Card
        LinearLayout infoCard = new LinearLayout(activity);
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(pad16, pad14, pad16, pad14);
        infoCard.setBackground(UiDesign.createCardDrawable(palette, dp(16)));
        LinearLayout.LayoutParams infoCardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        infoCardLp.bottomMargin = dp(12);
        sheet.content.addView(infoCard, infoCardLp);

        String[] steps = {
                Translator.get(Keys.LoginQrStep1),
                Translator.get(Keys.LoginQrStep2),
                Translator.get(Keys.LoginQrStep3)
        };
        for (int i = 0; i < steps.length; i++) {
            TextView stepTv = new TextView(activity);
            stepTv.setText(steps[i]);
            stepTv.setTextColor(palette.textSecondary);
            stepTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            stepTv.setLineSpacing(dp(2), 1.0f);
            LinearLayout.LayoutParams stepLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i < steps.length - 1) stepLp.bottomMargin = dp(8);
            infoCard.addView(stepTv, stepLp);
        }

        // 3. Pinned Refresh Action Button
        this.refreshBtn = new TextView(activity);
        this.refreshBtn.setText(Translator.get(Keys.LoginQrRefresh));
        this.refreshBtn.setTextColor(Color.WHITE);
        this.refreshBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        this.refreshBtn.setTypeface(mediumTf);
        this.refreshBtn.setGravity(Gravity.CENTER);
        this.refreshBtn.setBackground(UiDesign.createPrimaryButtonDrawable(palette, dp(14)));
        this.refreshBtn.setPadding(pad16, dp(12), pad16, dp(12));
        UiDesign.attachPressScale(this.refreshBtn);
        this.refreshBtn.setOnClickListener(v -> {
            if (!closed) {
                requestExportToken(true);
            }
        });
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sheet.addPinnedFooter(this.refreshBtn, refreshLp);

        sheet.dialog.setOnDismissListener(d -> cleanup());
    }

    public static void show(Activity activity, Object loginActivity, int account) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || loginActivity == null) {
            return;
        }
        QrLoginSheet prev = activeSheetRef.get();
        if (prev != null && !prev.closed) {
            prev.sheet.dismiss();
        }
        ensureUpdateLoginTokenHook();

        QrLoginSheet created = new QrLoginSheet(activity, loginActivity, account);
        activeSheetRef = new WeakReference<>(created);
        created.registerForkObserverIfAvailable();
        created.sheet.present(created.palette.light);
        created.requestExportToken(true);
    }

    public static void onHostPausedOrDestroyed() {
        QrLoginSheet current = activeSheetRef.get();
        if (current != null && !current.closed) {
            current.sheet.dismiss();
        }
    }

    private void requestExportToken(boolean resetVisual) {
        if (closed) return;
        if (exportInFlight) {
            exportRequestedAfterCurrent = true;
            return;
        }
        cancelScheduledRunnables();
        exportRequestedAfterCurrent = false;

        Object tlReq = ClassLoad.newTlInstance(ClassNames.TL_AUTH_EXPORT_LOGIN_TOKEN);
        if (tlReq == null) {
            showError(Translator.get(Keys.LoginQrErrorGeneric));
            return;
        }

        LoginCredentials.Credentials creds = LoginCredentials.resolve();
        ReflectHelper.setIntField(tlReq, "api_id", creds.apiId);
        ReflectHelper.setObjectField(tlReq, "api_hash", creds.apiHash);
        ArrayList<Long> activeIds = LoginCredentials.collectActiveUserIds();
        Object existingExcept = ReflectHelper.getObjectField(tlReq, "except_ids");
        if (existingExcept instanceof ArrayList) {
            @SuppressWarnings("unchecked")
            ArrayList<Long> list = (ArrayList<Long>) existingExcept;
            list.clear();
            list.addAll(activeIds);
        } else {
            ReflectHelper.setObjectField(tlReq, "except_ids", activeIds);
        }

        exportInFlight = true;
        if (resetVisual && lastQrBitmap == null) {
            loadingBar.setVisibility(View.VISIBLE);
            setStatus(Translator.get(Keys.LoginQrLoading), false);
        } else {
            setStatus(Translator.get(Keys.LoginQrStatusRefreshing), false);
        }
        refreshBtn.setEnabled(false);
        refreshBtn.setAlpha(0.65f);

        final int reqGen = ++generation;
        exportReqId = sendRequest(tlReq, FLAGS_LOGIN_TOKEN, (response, error) -> mainHandler.post(() -> {
            if (closed || reqGen != generation) return;
            exportInFlight = false;
            exportReqId = 0;
            refreshBtn.setEnabled(true);
            refreshBtn.setAlpha(1f);
            handleTokenResponse(response, error, reqGen);
        }));
        if (exportReqId == 0) {
            exportInFlight = false;
            refreshBtn.setEnabled(true);
            refreshBtn.setAlpha(1f);
            showError(Translator.get(Keys.LoginQrErrorGeneric));
        }
    }

    private void handleTokenResponse(Object response, Object error, int reqGen) {
        if (closed || reqGen != generation) return;
        if (error != null) {
            String errText = extractErrorText(error);
            handleRpcError(errText);
            return;
        }
        if (ClassLoad.isTlInstance(response, ClassNames.TL_AUTH_LOGIN_TOKEN, "TL_auth_loginToken")) {
            byte[] tokenBytes = (byte[]) ReflectHelper.getObjectField(response, "token");
            int expires = ReflectHelper.getIntField(response, "expires");
            if (tokenBytes == null || tokenBytes.length == 0) {
                showError(Translator.get(Keys.LoginQrErrorGeneric));
                return;
            }
            String uri = "tg://login?token=" + Base64.encodeToString(
                    tokenBytes, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
            this.tokenExpiresAtSec = expires;
            renderAndDisplayQr(uri, reqGen);
            scheduleExpiryAndCountdown(expires);

            if (exportRequestedAfterCurrent) {
                exportRequestedAfterCurrent = false;
                requestExportToken(false);
            }
            return;
        }
        if (ClassLoad.isTlInstance(response, ClassNames.TL_AUTH_LOGIN_TOKEN_MIGRATE_TO, "TL_auth_loginTokenMigrateTo")) {
            int dcId = ReflectHelper.getIntField(response, "dc_id");
            byte[] migrateToken = (byte[]) ReflectHelper.getObjectField(response, "token");
            if (migrateToken == null || migrateToken.length == 0) {
                showError(Translator.get(Keys.LoginQrErrorGeneric));
                return;
            }
            cancelScheduledRunnables();
            loadingBar.setVisibility(View.VISIBLE);
            setStatus(String.format(Locale.getDefault(), Translator.get(Keys.LoginQrStatusMigrating), dcId), false);
            importLoginTokenFromDc(dcId, migrateToken, reqGen);
            return;
        }
        if (ClassLoad.isTlInstance(response, ClassNames.TL_AUTH_LOGIN_TOKEN_SUCCESS, "TL_auth_loginTokenSuccess")) {
            cancelScheduledRunnables();
            Object authorization = ReflectHelper.getObjectField(response, "authorization");
            if (authorization == null) {
                showError(Translator.get(Keys.LoginQrErrorGeneric));
                return;
            }
            setStatus(Translator.get(Keys.LoginQrStatusAuthorizing), false);
            completeAuthSuccess(authorization);
            return;
        }
        showError(Translator.get(Keys.LoginQrErrorGeneric));
    }

    private void importLoginTokenFromDc(int dcId, byte[] tokenBytes, int reqGen) {
        Object cm = getConnectionsManagerObj();
        Object importReq = ClassLoad.newTlInstance(ClassNames.TL_AUTH_IMPORT_LOGIN_TOKEN);
        if (cm == null || importReq == null) {
            showError(Translator.get(Keys.LoginQrErrorGeneric));
            return;
        }
        setDefaultDatacenterId(cm, dcId);
        ReflectHelper.setObjectField(importReq, "token", tokenBytes);
        importReqId = sendRequest(importReq, FLAGS_LOGIN_TOKEN, (response, error) -> mainHandler.post(() -> {
            if (closed || reqGen != generation) return;
            importReqId = 0;
            handleTokenResponse(response, error, reqGen);
        }));
    }

    private void handleRpcError(String errText) {
        String safeText = errText != null ? errText : "";
        if (safeText.contains("SESSION_PASSWORD_NEEDED")) {
            requestTwoFactorPassword();
            return;
        }
        if (safeText.contains("AUTH_TOKEN_EXPIRED") || safeText.contains("AUTH_TOKEN_INVALID")) {
            requestExportToken(false);
            return;
        }
        int floodSec = parseFloodWaitSeconds(safeText);
        if (floodSec > 0) {
            showError(String.format(Locale.getDefault(), Translator.get(Keys.LoginQrStatusFloodWait), floodSec));
            return;
        }
        showError(safeText.isEmpty() ? Translator.get(Keys.LoginQrErrorGeneric) : safeText);
    }

    private void requestTwoFactorPassword() {
        cancelScheduledRunnables();
        loadingBar.setVisibility(View.VISIBLE);
        setStatus(Translator.get(Keys.LoginQrStatusPassword), false);

        Object getPwdReq = ClassLoad.newTlInstance(ClassNames.TL_ACCOUNT_GET_PASSWORD);
        if (getPwdReq == null) {
            showError("SESSION_PASSWORD_NEEDED");
            return;
        }
        final int reqGen = generation;
        passwordReqId = sendRequest(getPwdReq, FLAGS_GET_PASSWORD, (response, error) -> mainHandler.post(() -> {
            if (closed || reqGen != generation) return;
            passwordReqId = 0;
            if (error != null || response == null) {
                String msg = extractErrorText(error);
                showError(msg != null && !msg.isEmpty() ? msg : Translator.get(Keys.LoginQrErrorGeneric));
                return;
            }
            openTwoFactorStep(response);
        }));
    }

    private void openTwoFactorStep(Object passwordObj) {
        String hex = serializeTlToHex(passwordObj);
        if (hex == null || hex.isEmpty()) {
            showError("2FA serialization error");
            return;
        }
        Bundle params = new Bundle();
        params.putString("password", hex);
        sheet.dismiss();
        invokeSetPage(LOGIN_PAGE_TWO_STEP, true, params, false);
    }

    private void completeAuthSuccess(Object authorization) {
        sheet.dismiss();
        mainHandler.postDelayed(() -> invokeOnAuthSuccess(authorization, false), 140L);
    }

    private void renderAndDisplayQr(String uri, int reqGen) {
        if (uri.equals(lastEncodedUri) && lastQrBitmap != null) {
            loadingBar.setVisibility(View.GONE);
            qrImageView.setImageBitmap(lastQrBitmap);
            qrImageView.setAlpha(1f);
            return;
        }
        lastEncodedUri = uri;
        final int sizePx = Math.max(dp(204), 480);
        final int fgColor = palette.light ? Color.parseColor("#111827") : Color.parseColor("#0B1220");
        QR_RENDER_EXECUTOR.execute(() -> {
            Bitmap bmp;
            try {
                bmp = QrCodeEncoder.renderBitmap(uri, sizePx, fgColor, Color.WHITE);
            } catch (Throwable t) {
                Logger.e(t);
                return;
            }
            mainHandler.post(() -> {
                if (closed || reqGen != generation) {
                    if (bmp != null && !bmp.isRecycled()) {
                        bmp.recycle();
                    }
                    return;
                }
                Bitmap prev = lastQrBitmap;
                lastQrBitmap = bmp;
                loadingBar.setVisibility(View.GONE);
                qrImageView.setImageBitmap(bmp);
                if (prev != null && prev != bmp && !prev.isRecycled()) {
                    prev.recycle();
                }
                if (qrImageView.getAlpha() < 1f) {
                    qrImageView.animate().alpha(1f).setDuration(180).start();
                }
            });
        });
    }

    private void scheduleExpiryAndCountdown(int expiresEpochSec) {
        int nowSec = ConnectionsManager.getInstance(account).getCurrentTime();
        int remainingSec = expiresEpochSec - nowSec;
        if (remainingSec < 5 || remainingSec > 180) {
            remainingSec = DEFAULT_EXPIRE_FALLBACK_SEC;
        }
        final int refreshDelaySec = remainingSec;

        refreshRunnable = () -> {
            if (!closed) {
                requestExportToken(false);
            }
        };
        mainHandler.postDelayed(refreshRunnable, refreshDelaySec * 1000L);

        countdownRunnable = new Runnable() {
            @Override
            public void run() {
                if (closed) return;
                int now = ConnectionsManager.getInstance(account).getCurrentTime();
                int left = Math.max(0, tokenExpiresAtSec - now);
                if (tokenExpiresAtSec <= 0 || left > 180) {
                    left = refreshDelaySec;
                }
                if (!exportInFlight) {
                    setStatus(String.format(
                            Locale.getDefault(),
                            Translator.get(Keys.LoginQrStatusExpires),
                            left), false);
                }
                if (left > 0) {
                    mainHandler.postDelayed(this, 1000L);
                }
            }
        };
        mainHandler.post(countdownRunnable);
    }

    private void onUpdateLoginTokenReceived() {
        mainHandler.post(() -> {
            if (!closed) {
                requestExportToken(false);
            }
        });
    }

    private void setStatus(String text, boolean isError) {
        statusPill.setText(text);
        int fg = isError ? palette.nativeChipConflictText : palette.accentBlue;
        int bg = isError ? palette.nativeChipConflictBg : palette.accentSoft;
        statusPill.setTextColor(fg);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bg);
        d.setCornerRadius(dp(20));
        statusPill.setBackground(d);
    }

    private void showError(String message) {
        loadingBar.setVisibility(View.GONE);
        refreshBtn.setEnabled(true);
        refreshBtn.setAlpha(1f);
        setStatus(message, true);
    }

    private void cancelScheduledRunnables() {
        if (refreshRunnable != null) {
            mainHandler.removeCallbacks(refreshRunnable);
            refreshRunnable = null;
        }
        if (countdownRunnable != null) {
            mainHandler.removeCallbacks(countdownRunnable);
            countdownRunnable = null;
        }
    }

    private void cleanup() {
        if (closed) return;
        closed = true;
        exportInFlight = false;
        exportRequestedAfterCurrent = false;
        cancelScheduledRunnables();
        unregisterForkObserverIfNeeded();

        qrImageView.setImageDrawable(null);
        if (lastQrBitmap != null && !lastQrBitmap.isRecycled()) {
            lastQrBitmap.recycle();
        }
        lastQrBitmap = null;

        Object cm = getConnectionsManagerObj();
        if (cm != null) {
            cancelRequestQuiet(cm, exportReqId);
            cancelRequestQuiet(cm, importReqId);
            cancelRequestQuiet(cm, passwordReqId);
        }
        exportReqId = 0;
        importReqId = 0;
        passwordReqId = 0;

        WeakReference<QrLoginSheet> current = activeSheetRef;
        if (current != null && current.get() == this) {
            activeSheetRef = new WeakReference<>(null);
        }
    }

    private Object getConnectionsManagerObj() {
        return ConnectionsManager.getInstance(account).getInstanceObject();
    }

    private int sendRequest(Object tlReq, int flags, RequestDelegate.requestDelegate callback) {
        Object cm = getConnectionsManagerObj();
        Object delegate = RequestDelegate.run(callback);
        if (cm == null || tlReq == null || delegate == null) return 0;

        Class<?> tlObjCls = ClassLoad.getClass(ClassNames.TL_OBJECT, Utils.classLoader, false);
        Class<?> reqDelCls = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE, Utils.classLoader, false);
        if (tlObjCls != null && reqDelCls != null) {
            Method m3 = ReflectHelper.findMethodExactIfExists(
                    cm.getClass(), "sendRequest", tlObjCls, reqDelCls, int.class);
            if (m3 != null) {
                try {
                    Object res = m3.invoke(cm, tlReq, delegate, flags);
                    if (res instanceof Integer) return (Integer) res;
                } catch (Throwable t) {
                    Logger.e(t);
                }
            }
        }
        Method m2 = (tlObjCls != null && reqDelCls != null)
                ? ReflectHelper.findMethodExactIfExists(cm.getClass(), "sendRequest", tlObjCls, reqDelCls)
                : null;
        if (m2 != null) {
            try {
                Object res = m2.invoke(cm, tlReq, delegate);
                if (res instanceof Integer) return (Integer) res;
            } catch (Throwable t) {
                Logger.e(t);
            }
        }
        ConnectionsManager.getInstance(account).sendRequest(tlReq, delegate);
        return -1;
    }

    private static void cancelRequestQuiet(Object cm, int reqId) {
        if (reqId <= 0) return;
        try {
            Method m = ReflectHelper.findMethodExactIfExists(cm.getClass(), "cancelRequest", int.class, boolean.class);
            if (m != null) {
                m.invoke(cm, reqId, true);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void setDefaultDatacenterId(Object cm, int dcId) {
        try {
            Method m = ReflectHelper.findMethodExactIfExists(cm.getClass(), "setDefaultDatacenterId", int.class);
            if (m != null) {
                m.invoke(cm, dcId);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private void invokeSetPage(int page, boolean animated, Bundle params, boolean back) {
        try {
            String mapped = Obfuscate.getMethodName("LoginActivity", "setPage");
            Method m = ReflectHelper.findMethodExactIfExists(
                    loginActivity.getClass(), mapped, int.class, boolean.class, Bundle.class, boolean.class);
            if (m == null && !"setPage".equals(mapped)) {
                m = ReflectHelper.findMethodExactIfExists(
                        loginActivity.getClass(), "setPage", int.class, boolean.class, Bundle.class, boolean.class);
            }
            if (m != null) {
                m.setAccessible(true);
                m.invoke(loginActivity, page, animated, params, back);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private void invokeOnAuthSuccess(Object authorization, boolean signup) {
        try {
            String mapped = Obfuscate.getMethodName("LoginActivity", "onAuthSuccess");
            Method target = findTwoArgAuthMethod(loginActivity.getClass(), mapped, authorization);
            if (target == null && !"onAuthSuccess".equals(mapped)) {
                target = findTwoArgAuthMethod(loginActivity.getClass(), "onAuthSuccess", authorization);
            }
            if (target != null) {
                target.setAccessible(true);
                target.invoke(loginActivity, authorization, signup);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Method findTwoArgAuthMethod(Class<?> loginCls, String name, Object auth) {
        if (name == null) return null;
        for (Method m : loginCls.getDeclaredMethods()) {
            if (!name.equals(m.getName())) continue;
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 2 && params[1] == boolean.class && params[0].isInstance(auth)) {
                return m;
            }
        }
        return null;
    }

    private static String serializeTlToHex(Object tlObj) {
        try {
            int size = (int) ReflectHelper.callMethod(tlObj, "getObjectSize");
            Class<?> sdCls = ClassLoad.getClass(ClassNames.SERIALIZED_DATA, Utils.classLoader, false);
            if (sdCls == null) return null;
            Constructor<?> ctor = sdCls.getDeclaredConstructor(int.class);
            ctor.setAccessible(true);
            Object sd = ctor.newInstance(size);
            ReflectHelper.callMethod(tlObj, "serializeToStream", sd);
            byte[] bytes = (byte[]) ReflectHelper.callMethod(sd, "toByteArray");
            if (bytes == null) return null;
            return bytesToHex(bytes);
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }

    static String bytesToHex(byte[] bytes) {
        final char[] hex = "0123456789ABCDEF".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = hex[v >>> 4];
            out[i * 2 + 1] = hex[v & 0x0F];
        }
        return new String(out);
    }

    private static String extractErrorText(Object err) {
        if (err == null) return null;
        try {
            String mapped = Obfuscate.getFieldName("TL_error", "text");
            Object val = ReflectHelper.getObjectField(err, mapped);
            if (val instanceof String) return (String) val;
        } catch (Throwable ignored) {
        }
        try {
            Object val = ReflectHelper.getObjectField(err, "text");
            if (val instanceof String) return (String) val;
        } catch (Throwable ignored) {
        }
        return null;
    }

    static int parseFloodWaitSeconds(String errText) {
        if (errText == null) return 0;
        String prefix = "FLOOD_WAIT_";
        int idx = errText.indexOf(prefix);
        if (idx < 0) return 0;
        int start = idx + prefix.length();
        int end = start;
        while (end < errText.length() && Character.isDigit(errText.charAt(end))) {
            end++;
        }
        if (end <= start) return 0;
        try {
            return Integer.parseInt(errText.substring(start, end));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static void ensureUpdateLoginTokenHook() {
        if (updateLoginTokenHookInstalled) return;
        updateLoginTokenHookInstalled = true;
        try {
            Class<?> updateCls = ClassLoad.getClass(ClassNames.TL_UPDATE_LOGIN_TOKEN, Utils.classLoader, false);
            if (updateCls != null) {
                BaseMethodHook hook = new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        QrLoginSheet active = activeSheetRef.get();
                        if (active != null && !active.closed) {
                            active.onUpdateLoginTokenReceived();
                        }
                    }
                };
                for (Constructor<?> ctor : updateCls.getDeclaredConstructors()) {
                    XposedCompat.hookConstructor(ctor, hook);
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private void registerForkObserverIfAvailable() {
        try {
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (ncCls == null) return;
            Field idField = ReflectHelper.findFieldIfExists(ncCls, "onUpdateLoginToken");
            if (idField == null || idField.getType() != int.class) return;
            int id = idField.getInt(null);
            Class<?> delCls = ReflectHelper.findClassIfExists(
                    "org.telegram.messenger.NotificationCenter$NotificationCenterDelegate", Utils.classLoader);
            if (delCls == null) return;
            Method addM = ReflectHelper.findMethodExactIfExists(ncCls, "addObserver", delCls, int.class);
            if (addM == null) return;
            Object ncInst = ReflectHelper.callStaticMethod(
                    ncCls, Obfuscate.getMethodName("NotificationCenter", "getInstance"), account);
            if (ncInst == null) return;
            Object proxy = Proxy.newProxyInstance(
                    Utils.classLoader,
                    new Class[]{ delCls },
                    (p, m, args) -> {
                        if (!closed && args != null && args.length >= 1
                                && args[0] instanceof Integer && ((Integer) args[0]) == id) {
                            onUpdateLoginTokenReceived();
                        }
                        return null;
                    });
            addM.invoke(ncInst, proxy, id);
            this.forkNotifObserver = proxy;
            this.forkNotifId = id;
        } catch (Throwable ignored) {
        }
    }

    private void unregisterForkObserverIfNeeded() {
        if (forkNotifObserver == null || forkNotifId < 0) return;
        try {
            Class<?> ncCls = ClassLoad.getClass(ClassNames.NOTIFICATION_CENTER, Utils.classLoader, false);
            if (ncCls == null) return;
            Class<?> delCls = ReflectHelper.findClassIfExists(
                    "org.telegram.messenger.NotificationCenter$NotificationCenterDelegate", Utils.classLoader);
            if (delCls == null) return;
            Method remM = ReflectHelper.findMethodExactIfExists(ncCls, "removeObserver", delCls, int.class);
            if (remM == null) return;
            Object ncInst = ReflectHelper.callStaticMethod(
                    ncCls, Obfuscate.getMethodName("NotificationCenter", "getInstance"), account);
            if (ncInst != null) {
                remM.invoke(ncInst, forkNotifObserver, forkNotifId);
            }
        } catch (Throwable ignored) {
        } finally {
            forkNotifObserver = null;
            forkNotifId = -1;
        }
    }

    private int dp(float v) {
        return Math.round(v * activity.getResources().getDisplayMetrics().density);
    }
}
