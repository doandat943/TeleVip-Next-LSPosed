package com.magiii.televipnext.core.utils;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.os.Build;
import android.os.IBinder;
import android.os.PersistableBundle;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;


/**
 * Shared Android context, UI metrics, typography, clipboard, IME, and toast helpers
 * consolidated from per-feature and per-sheet copies across the codebase.
 */
public final class AndroidHelpers {

    private static final class TypefaceHolder {
        static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        static final Typeface MEDIUM_BOLD = Typeface.create("sans-serif-medium", Typeface.BOLD);
    }

    private AndroidHelpers() {}

    public static int dp(Context ctx, float value) {
        float d = (ctx != null && ctx.getResources() != null)
                ? ctx.getResources().getDisplayMetrics().density
                : 2f;
        return Math.round(value * d);
    }

    /**
     * Resolves a stable host {@link Context}, preferring {@code applicationContext} then
     * {@link HostApplicationContext#getApplicationContext()} then {@link Utils#getCurrentActivity()}.
     */
    public static Context resolveContext(Context provided) {
        if (provided != null) {
            Context app = provided.getApplicationContext();
            return app != null ? app : provided;
        }
        Context app = HostApplicationContext.getApplicationContext();
        if (app != null) return app;
        return Utils.getCurrentActivity();
    }

    /**
     * Reads {@code android:dimen/status_bar_height} in pixels with a {@code 28dp} fallback.
     */
    public static int getStatusBarHeightPx(Context ctx) {
        try {
            if (ctx != null && ctx.getResources() != null) {
                int resId = ctx.getResources().getIdentifier("status_bar_height", "dimen", "android");
                if (resId > 0) {
                    int h = ctx.getResources().getDimensionPixelSize(resId);
                    if (h > 0) return h;
                }
            }
        } catch (Throwable ignored) {}
        return dp(ctx, 28f);
    }

    public static Typeface mediumTypeface() {
        return TypefaceHolder.MEDIUM;
    }

    public static Typeface mediumBoldTypeface() {
        return TypefaceHolder.MEDIUM_BOLD;
    }

    /**
     * Unwraps up to 16 {@link ContextWrapper} layers looking for a live {@link Activity}.
     */
    public static Activity resolveActivity(Context ctx) {
        Context cur = ctx;
        for (int i = 0; i < 16 && cur != null; i++) {
            if (cur instanceof Activity) {
                Activity a = (Activity) cur;
                return (!a.isFinishing() && !a.isDestroyed()) ? a : null;
            }
            if (!(cur instanceof ContextWrapper)) {
                break;
            }
            Context next = ((ContextWrapper) cur).getBaseContext();
            if (next == cur) {
                break;
            }
            cur = next;
        }
        return null;
    }

    /**
     * Resolves an {@link Activity} from {@code ctx} or falls back to {@link Utils#getCurrentActivity()}.
     */
    public static Activity resolveActivityOrCurrent(Context ctx) {
        Activity resolved = resolveActivity(ctx);
        if (resolved != null) {
            return resolved;
        }
        Activity current = Utils.getCurrentActivity();
        return (current != null && !current.isFinishing() && !current.isDestroyed()) ? current : null;
    }

    public static Activity resolveActivityFromView(Object maybeView) {
        return resolveActivityOrCurrent(maybeView instanceof View ? ((View) maybeView).getContext() : null);
    }

    public static boolean copyToClipboard(Context ctx, String text) {
        return copyToClipboard(ctx, "TeleVip Next", text, false);
    }

    public static boolean copyToClipboard(Context ctx, String label, String text) {
        return copyToClipboard(ctx, label, text, false);
    }

    public static boolean copyToClipboard(Context ctx, String label, String text, boolean sensitive) {
        if (ctx == null || text == null) {
            return false;
        }
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) {
                return false;
            }
            String safeLabel = !TextUtils.isEmpty(label) ? label : "TeleVip Next";
            ClipData clip = ClipData.newPlainText(safeLabel, text);
            if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static String readClipboardText(Context ctx) {
        if (ctx == null) {
            return null;
        }
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) {
                return null;
            }
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                return null;
            }
            CharSequence cs = clip.getItemAt(0).coerceToText(ctx);
            return cs != null ? cs.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void hideKeyboard(Context ctx, View focusView) {
        if (ctx == null && focusView == null) {
            return;
        }
        try {
            Context targetCtx = ctx != null ? ctx : focusView.getContext();
            View tokenView = focusView;
            if (tokenView == null && targetCtx instanceof Activity) {
                tokenView = ((Activity) targetCtx).getCurrentFocus();
            }
            IBinder token = tokenView != null ? tokenView.getWindowToken() : null;
            if (token == null || targetCtx == null) {
                return;
            }
            InputMethodManager imm = (InputMethodManager) targetCtx.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(token, 0);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void showToast(Context ctx, String text) {
        showToast(ctx, text, false);
    }

    public static void showToast(Context ctx, String text, boolean longDuration) {
        if (TextUtils.isEmpty(text)) {
            return;
        }
        MainThread.runOrPost(() -> {
            try {
                Context target = ctx != null ? ctx : Utils.getCurrentActivity();
                if (target == null) {
                    target = HostApplicationContext.getApplicationContext();
                }
                if (target != null) {
                    Toast.makeText(target, text, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
                }
            } catch (Throwable ignored) {
            }
        });
    }
}
