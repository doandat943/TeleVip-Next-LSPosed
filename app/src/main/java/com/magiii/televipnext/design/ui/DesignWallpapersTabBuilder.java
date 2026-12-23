package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.DesignLayerPolicy;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.features.ui.theming.TelegramAtmosphereHook;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperConfig;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperRenderer;
import com.magiii.televipnext.features.ui.wallpaper.WallpaperStorage;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tab 2 ("Wallpapers") builder extracted from {@link DesignStudioSheet}.
 * Presents Chat Background customization with a live interactive preview card, miniature visual
 * mode tiles, blur adjustment, and per-chat override controls.
 */
final class DesignWallpapersTabBuilder {

    private static final Object PHOTO_CACHE_LOCK = new Object();
    private static String sChatPhotoKey;
    private static Bitmap sChatPhotoBmp;

    private static final int MAX_PREVIEW_CACHE_ENTRIES = 12;
    private static final Map<String, Bitmap> PREVIEW_BMP_CACHE =
            new LinkedHashMap<String, Bitmap>(MAX_PREVIEW_CACHE_ENTRIES, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
                    return size() > MAX_PREVIEW_CACHE_ENTRIES;
                }
            };
    private static final Set<String> IN_FLIGHT_KEYS = new HashSet<>();

    private DesignWallpapersTabBuilder() {}

    static void populateWallpapersTab(
            final Activity activity,
            final LinearLayout page,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final Runnable notifyAndRebind,
            final java.util.function.Consumer<String> showSheetToast,
            final java.util.function.BooleanSupplier isSheetShowing,
            final UiSheetScope ui) {
        page.removeAllViews();

        final DesignConfig.State cfg = DesignConfig.getState();
        final boolean isDark = !p.light;
        final boolean amoled = isDark && cfg.amoledBlackTelegram;
        final AtmospherePack activePack = cfg.applyAtmosphereToTelegram
                ? AtmosphereEngine.resolveActivePack()
                : AtmospherePacks.NONE;

        final String chatMode = DesignConfig.normalizeWallpaperMode(cfg.telegramChatWallpaperMode);
        final boolean hasChatPhoto = WallpaperStorage.hasChatWallpaper(activity);
        final Bitmap[] chatPhotoHolder = {peekCachedPhoto(WallpaperStorage.getChatWallpaperFile(activity))};
        final List<View> photoConsumers = new ArrayList<>();

        // 1. Live Interactive Chat Wallpaper Preview Card
        final boolean showAtmBackdrop = DesignLayerPolicy.shouldShowTelegramChatBackdrop(cfg, activePack, isDark, false);
        final WallpaperPreviewBanner previewBanner = new WallpaperPreviewBanner(
                activity, p, mediumTf, rtl, isDark, amoled, activePack, showAtmBackdrop,
                chatMode, cfg.telegramChatWallpaperBlur, chatPhotoHolder);
        photoConsumers.add(previewBanner.backdropView);
        page.addView(previewBanner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 152)));

        // 2. Chat Wallpaper Card
        final LinearLayout chatCard = UiSheetComponents.createCard(activity, p);
        String[] chatModes = {
                DesignConfig.WALLPAPER_MODE_TELEGRAM,
                DesignConfig.WALLPAPER_MODE_GRADIENT,
                DesignConfig.WALLPAPER_MODE_PATTERN,
                DesignConfig.WALLPAPER_MODE_IMAGE
        };
        String[] chatLabels = {
                Translator.get(Keys.DesignChatWallpaperTelegram),
                Translator.get(Keys.DesignWallpaperGradient),
                Translator.get(Keys.DesignWallpaperPattern),
                Translator.get(Keys.DesignWallpaperPhoto)
        };
        int chatSelectedIdx = indexOfString(chatModes, chatMode);
        chatCard.addView(DesignStudioWidgets.buildCardHeaderWithPill(
                activity, p, mediumTf, rtl,
                p.accentBlue, UiVectorIcons.ICON_MEDIA,
                Translator.get(DesignStudioSheet.OPT_CHAT_WALLPAPER_MODE.titleKey),
                chatLabels[chatSelectedIdx]));
        chatCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout chatModeWrap = new LinearLayout(activity);
        chatModeWrap.setOrientation(LinearLayout.VERTICAL);
        chatModeWrap.setPadding(
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12),
                AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12));

        final Runnable pickCustomChatPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                boolean saved = WallpaperStorage.saveChatWallpaperFromUri(activity, uri);
                if (saved) invalidateCachedPhoto();
                activity.runOnUiThread(() -> {
                    if (!isSheetShowing.getAsBoolean()) return;
                    if (!saved) {
                        showSheetToast.accept(Translator.get(Keys.DesignWallpaperImageFailedToast));
                        return;
                    }
                    DesignConfig.update(s -> {
                        s.telegramChatWallpaperImageVer = System.currentTimeMillis();
                        s.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_IMAGE;
                    });
                    showSheetToast.accept(Translator.get(Keys.DesignChatWallpaperSavedToast));
                    notifyAndRebind.run();
                });
            });
        });

        LinearLayout chatTileRow = new LinearLayout(activity);
        chatTileRow.setOrientation(LinearLayout.HORIZONTAL);
        chatTileRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        int tileGap = AndroidHelpers.dp(activity, 8);
        for (int i = 0; i < chatModes.length; i++) {
            final String modeVal = chatModes[i];
            boolean selected = modeVal.equals(chatMode);
            WallpaperThumbView thumb = new WallpaperThumbView(
                    activity, modeVal, p.tokens, activePack, isDark, amoled, chatPhotoHolder);
            if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(modeVal)) {
                photoConsumers.add(thumb);
            }
            LinearLayout tile = buildVisualModeTile(activity, p, mediumTf, rtl, thumb, chatLabels[i], selected, () -> {
                if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(modeVal)
                        && !WallpaperStorage.hasChatWallpaper(activity)) {
                    pickCustomChatPhoto.run();
                    return;
                }
                if (!modeVal.equals(DesignConfig.getState().telegramChatWallpaperMode)) {
                    DesignConfig.setTelegramChatWallpaperMode(modeVal);
                    notifyAndRebind.run();
                }
            });
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) tLp.setMarginStart(tileGap);
            chatTileRow.addView(tile, tLp);
        }
        chatModeWrap.addView(chatTileRow, UiSheetComponents.matchWrap());

        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(chatMode)) {
            addPhotoActionRow(activity, p, mediumTf, chatModeWrap,
                    Translator.get(Keys.DesignWallpaperChoosePhoto),
                    Translator.get(Keys.DesignWallpaperClearPhoto),
                    hasChatPhoto,
                    pickCustomChatPhoto,
                    () -> {
                        WallpaperStorage.clearChatWallpaper(activity);
                        invalidateCachedPhoto();
                        DesignConfig.update(s -> {
                            s.telegramChatWallpaperImageVer = System.currentTimeMillis();
                            s.telegramChatWallpaperMode = DesignConfig.WALLPAPER_MODE_TELEGRAM;
                        });
                        notifyAndRebind.run();
                    });
        }
        chatCard.addView(chatModeWrap);
        ui.bind(chatModeWrap, DesignStudioSheet.OPT_CHAT_WALLPAPER_MODE);

        ui.slider(
                chatCard, DesignStudioSheet.OPT_CHAT_WALLPAPER_BLUR,
                0, 25, 1, cfg.telegramChatWallpaperBlur,
                String::valueOf,
                (v, fromUser, finished) -> {
                    previewBanner.setChatBlur(v);
                    if (finished) {
                        DesignConfig.setTelegramChatWallpaperBlur(v);
                    }
                },
                true);

        boolean overrideToggleEnabled = !DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(chatMode) || showAtmBackdrop;
        LinearLayout overrideWrap = new LinearLayout(activity);
        overrideWrap.setOrientation(LinearLayout.VERTICAL);
        ui.toggle(
                overrideWrap,
                DesignStudioSheet.OPT_WALLPAPER_OVERRIDE_GROUP_THEMES,
                ChatWallpaperConfig::isOverrideGroupThemeWallpapers,
                v -> {
                    ChatWallpaperConfig.setOverrideGroupThemeWallpapers(v);
                    ChatWallpaperEngine.invalidateCache();
                    TelegramAtmosphereHook.applyChatWallpaperLiveAll();
                    Theme.reloadWallpaper();
                },
                null,
                true);
        overrideWrap.setAlpha(overrideToggleEnabled ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(overrideWrap, overrideToggleEnabled);
        chatCard.addView(overrideWrap, UiSheetComponents.matchWrap());

        int perChatCount = ChatWallpaperConfig.countOverrides();
        if (perChatCount > 0) {
            UiSheetComponents.addActionRow(
                    activity, p, mediumTf, rtl, chatCard,
                    Translator.get(Keys.DesignPerChatWallpapersClearAll, perChatCount),
                    p.tokens.dangerRed, true, () -> {
                        ChatWallpaperConfig.clearAllOverrides();
                        WallpaperStorage.clearAllPerChatWallpapers(activity);
                        ChatWallpaperEngine.invalidateCache();
                        TelegramAtmosphereHook.applyChatWallpaperLiveAll();
                        Theme.reloadWallpaper();
                        showSheetToast.accept(Translator.get(Keys.DesignPerChatWallpapersClearedToast));
                        notifyAndRebind.run();
                    });
        }
        page.addView(chatCard, UiSheetComponents.topMarginLp(activity, 10));

        // 3. Async Thumbnail Decoding for Custom Photo (never blocks UI thread)
        if (hasChatPhoto && chatPhotoHolder[0] == null) {
            decodePreviewPhotoAsync(activity, WallpaperStorage.getChatWallpaperFile(activity),
                    chatPhotoHolder, photoConsumers, isSheetShowing);
        }
    }

    private static Bitmap peekCachedPhoto(File file) {
        if (file == null || !file.isFile() || file.length() == 0) return null;
        String key = buildPhotoKey(file);
        synchronized (PHOTO_CACHE_LOCK) {
            if (key.equals(sChatPhotoKey) && sChatPhotoBmp != null && !sChatPhotoBmp.isRecycled()) {
                return sChatPhotoBmp;
            }
        }
        return null;
    }

    private static void invalidateCachedPhoto() {
        synchronized (PHOTO_CACHE_LOCK) {
            sChatPhotoKey = null;
            sChatPhotoBmp = null;
        }
    }

    private static String buildPhotoKey(File file) {
        return file.getAbsolutePath() + "|" + file.length() + "|" + file.lastModified();
    }

    private static void decodePreviewPhotoAsync(
            Activity activity,
            File file,
            Bitmap[] holder,
            List<View> consumers,
            java.util.function.BooleanSupplier isSheetShowing) {
        if (file == null || !file.isFile() || file.length() == 0) return;
        final String key = buildPhotoKey(file);
        WallpaperRenderer.executor().execute(() -> {
            Bitmap decoded = WallpaperRenderer.decodePreviewPhoto(file, 420);
            if (decoded == null) return;
            synchronized (PHOTO_CACHE_LOCK) {
                sChatPhotoKey = key;
                sChatPhotoBmp = decoded;
            }
            activity.runOnUiThread(() -> {
                if (!isSheetShowing.getAsBoolean()) return;
                holder[0] = decoded;
                for (View v : consumers) {
                    if (v != null) v.invalidate();
                }
            });
        });
    }

    private static LinearLayout buildVisualModeTile(
            Context ctx,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            WallpaperThumbView thumb,
            String label,
            boolean selected,
            Runnable onClick) {
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(
                AndroidHelpers.dp(ctx, 5),
                AndroidHelpers.dp(ctx, 5),
                AndroidHelpers.dp(ctx, 5),
                AndroidHelpers.dp(ctx, 7));

        float r = AndroidHelpers.dp(ctx, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, selected ? 1.6f : 0.75f)),
                selected ? p.accentBlue : p.divider);
        tile.setBackground(bg);
        tile.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        tile.setClipToOutline(true);
        UiDesign.attachPressScale(tile);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });

        FrameLayout thumbBox = new FrameLayout(ctx);
        int thumbH = AndroidHelpers.dp(ctx, 44);
        thumbBox.addView(thumb, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));
        if (selected) {
            FrameLayout checkCircle = createSelectedCheckBadge(ctx, p, 16, 10);
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                    AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 16),
                    Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            int m = AndroidHelpers.dp(ctx, 4);
            cLp.setMargins(m, m, m, m);
            thumbBox.addView(checkCircle, cLp);
        }
        tile.addView(thumbBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, thumbH));

        TextView lbl = new TextView(ctx);
        lbl.setText(label);
        lbl.setTextColor(selected ? p.tokens.accentText : p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        lbl.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
        lbl.setSingleLine(true);
        lbl.setEllipsize(TextUtils.TruncateAt.END);
        lbl.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lblLp = UiSheetComponents.matchWrap();
        lblLp.topMargin = AndroidHelpers.dp(ctx, 6);
        tile.addView(lbl, lblLp);

        return tile;
    }

    private static FrameLayout createSelectedCheckBadge(Context ctx, UiDesign.Palette p, int sizeDp, int iconDp) {
        FrameLayout checkCircle = new FrameLayout(ctx);
        GradientDrawable cBg = new GradientDrawable();
        cBg.setShape(GradientDrawable.OVAL);
        cBg.setColor(p.accentBlue);
        checkCircle.setBackground(cBg);
        checkCircle.setElevation(AndroidHelpers.dp(ctx, 1.5f));
        ImageView checkIv = new ImageView(ctx);
        checkIv.setImageDrawable(UiVectorIcons.checkIcon(p.tokens.onAccentText));
        int icPx = AndroidHelpers.dp(ctx, iconDp);
        checkCircle.addView(checkIv, new FrameLayout.LayoutParams(icPx, icPx, Gravity.CENTER));
        return checkCircle;
    }

    private static int indexOfString(String[] arr, String target) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(target)) return i;
        }
        return 0;
    }

    private static void addPhotoActionRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            LinearLayout container,
            String pickLabel,
            String clearLabel,
            boolean hasPhoto,
            Runnable onPick,
            Runnable onClear) {
        LinearLayout photoActions = new LinearLayout(activity);
        photoActions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams paLp = UiSheetComponents.matchWrap();
        paLp.topMargin = AndroidHelpers.dp(activity, 10);

        TextView pickBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, pickLabel, UiSheetComponents.BUTTON_SECONDARY);
        pickBtn.setOnClickListener(v -> onPick.run());

        if (hasPhoto) {
            LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 40), 1f);
            p1.setMarginEnd(AndroidHelpers.dp(activity, 8));
            photoActions.addView(pickBtn, p1);

            TextView clearBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, clearLabel, UiSheetComponents.BUTTON_DANGER);
            clearBtn.setOnClickListener(v -> onClear.run());
            photoActions.addView(clearBtn, new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 40), 1f));
        } else {
            photoActions.addView(pickBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 40)));
        }
        container.addView(photoActions, paLp);
    }

    private static final class MockScratch {
        final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final Matrix matrix = new Matrix();
        final Path path = new Path();

        MockScratch() {
            strokePaint.setStyle(Paint.Style.STROKE);
        }
    }

    private static String buildPreviewCacheKey(
            boolean isBanner,
            String mode,
            int w,
            int h,
            boolean isDark,
            boolean amoled,
            ColorTokens tokens,
            AtmospherePack pack,
            Bitmap photo) {
        int acc = tokens != null ? tokens.accentSeed : 0;
        int sec = tokens != null ? tokens.accentSecondarySeed : 0;
        String packId = (DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode) && pack != null) ? pack.id : "";
        String photoId = (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode) && photo != null && !photo.isRecycled())
                ? (System.identityHashCode(photo) + ":" + photo.getWidth() + "x" + photo.getHeight())
                : "0";
        return (isBanner ? "B|" : "T|") + mode + "|" + w + "x" + h
                + "|" + isDark + "|" + amoled
                + "|" + Integer.toHexString(acc) + "|" + Integer.toHexString(sec)
                + "|" + packId + "|" + photoId;
    }

    private static int resolvePlaceholderColor(
            String mode, ColorTokens tokens, boolean isDark, boolean amoled) {
        if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode)) {
            return isDark ? (amoled ? 0xFF040608 : 0xFF16212E) : 0xFFD4E6C5;
        }
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) {
            return isDark ? 0xFF1A2232 : 0xFFEAF0FA;
        }
        return WallpaperRenderer.resolveGradientColors(tokens, isDark, amoled)[0];
    }

    private static Bitmap getCachedPreviewBitmap(String key) {
        synchronized (PREVIEW_BMP_CACHE) {
            Bitmap bmp = PREVIEW_BMP_CACHE.get(key);
            return (bmp != null && !bmp.isRecycled()) ? bmp : null;
        }
    }

    private static void renderPreviewAsync(
            final View targetView,
            final String key,
            final String mode,
            final int w,
            final int h,
            final ColorTokens tokens,
            final AtmospherePack pack,
            final boolean isDark,
            final boolean amoled,
            final float d,
            final Bitmap photo) {
        synchronized (PREVIEW_BMP_CACHE) {
            if (!IN_FLIGHT_KEYS.add(key)) {
                return;
            }
        }
        WallpaperRenderer.executor().execute(() -> {
            Bitmap rendered = null;
            try {
                rendered = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(rendered);
                MockScratch sc = MOCK_SCRATCH.get();
                if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(mode)) {
                    drawTelegramDefaultMock(c, w, h, isDark, amoled, d);
                } else if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) {
                    if (photo != null && !photo.isRecycled()) {
                        WallpaperRenderer.drawCenterCroppedBitmap(c, photo, w, h, sc.bmpPaint, sc.matrix);
                    } else {
                        drawPhotoPlaceholder(c, w, h, tokens, isDark, d);
                    }
                } else {
                    WallpaperRenderer.drawWallpaperPreview(
                            c, w, h, mode, null, tokens, pack, isDark, amoled, sc.bmpPaint, sc.matrix);
                }
                rendered.setHasAlpha(false);
                synchronized (PREVIEW_BMP_CACHE) {
                    PREVIEW_BMP_CACHE.put(key, rendered);
                }
                targetView.post(() -> {
                    if (targetView.isAttachedToWindow()) {
                        targetView.invalidate();
                    }
                });
            } catch (Throwable ignored) {
                if (rendered != null && !rendered.isRecycled()) {
                    rendered.recycle();
                }
            } finally {
                synchronized (PREVIEW_BMP_CACHE) {
                    IN_FLIGHT_KEYS.remove(key);
                }
            }
        });
    }

    private static final ThreadLocal<MockScratch> MOCK_SCRATCH = new ThreadLocal<MockScratch>() {
        @Override
        protected MockScratch initialValue() {
            return new MockScratch();
        }
    };

    /**
     * Draws a stylized Telegram default chat wallpaper preview without touching Telegram's shared
     * {@code MotionBackgroundDrawable} instance.
     */
    private static void drawTelegramDefaultMock(
            Canvas canvas, int w, int h, boolean isDark, boolean amoled, float density) {
        MockScratch sc = MOCK_SCRATCH.get();
        Paint bgPaint = sc.bgPaint;
        int[] stops = isDark
                ? (amoled ? new int[]{0xFF040608, 0xFF080D14, 0xFF030507}
                          : new int[]{0xFF16212E, 0xFF1E2D3D, 0xFF131C27})
                : new int[]{0xFFD4E6C5, 0xFFBCE0CC, 0xFFE3ECBA};
        bgPaint.setShader(new LinearGradient(
                0f, 0f, w, h, stops, new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, bgPaint);
        bgPaint.setShader(null);

        Paint doodle = sc.strokePaint;
        doodle.setStrokeWidth(Math.max(1f, 1.1f * density));
        doodle.setColor(isDark
                ? (amoled ? 0x16FFFFFF : 0x1C94A3B8)
                : 0x24557A5C);
        float step = Math.max(14f * density, Math.min(w, h) * 0.28f);
        int cols = (int) (w / step) + 2;
        int rows = (int) (h / step) + 2;
        for (int r = 0; r < rows; r++) {
            float ox = (r & 1) == 1 ? step * 0.5f : 0f;
            for (int c = 0; c < cols; c++) {
                float cx = c * step + ox;
                float cy = r * step + step * 0.35f;
                float rad = step * 0.22f;
                if (((r + c) & 1) == 0) {
                    canvas.drawCircle(cx, cy, rad, doodle);
                } else {
                    canvas.drawRoundRect(
                            cx - rad, cy - rad * 0.72f, cx + rad, cy + rad * 0.72f,
                            rad * 0.45f, rad * 0.45f, doodle);
                }
            }
        }
    }

    /** Draws a crisp vector landscape illustration for the Photo tile before a photo is picked. */
    private static void drawPhotoPlaceholder(Canvas canvas, int w, int h, ColorTokens tokens, boolean isDark, float d) {
        MockScratch sc = MOCK_SCRATCH.get();
        Paint p = sc.fillPaint;
        int bgTop = ContrastGuard.blend(isDark ? 0xFF1A2232 : 0xFFEAF0FA, tokens.accentBlue, isDark ? 0.16f : 0.12f);
        int bgBot = ContrastGuard.blend(isDark ? 0xFF131926 : 0xFFF4F7FC, tokens.accentSecondary, isDark ? 0.14f : 0.10f);
        p.setShader(new LinearGradient(0f, 0f, 0f, h, bgTop, bgBot, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, p);

        p.setShader(null);
        int hillBack = ContrastGuard.withAlpha(tokens.accentSecondary, isDark ? 72 : 52);
        int hillFront = ContrastGuard.withAlpha(tokens.accentBlue, isDark ? 96 : 68);
        Path mountain = sc.path;
        mountain.reset();
        mountain.moveTo(0f, h);
        mountain.lineTo(w * 0.34f, h * 0.48f);
        mountain.lineTo(w * 0.68f, h);
        mountain.close();
        p.setColor(hillFront);
        canvas.drawPath(mountain, p);

        mountain.reset();
        mountain.moveTo(w * 0.38f, h);
        mountain.lineTo(w * 0.72f, h * 0.56f);
        mountain.lineTo(w, h);
        mountain.close();
        p.setColor(hillBack);
        canvas.drawPath(mountain, p);

        p.setColor(ContrastGuard.withAlpha(tokens.accentBlue, isDark ? 165 : 135));
        canvas.drawCircle(w * 0.74f, h * 0.28f, Math.max(3f * d, Math.min(w, h) * 0.11f), p);
    }

    /**
     * Miniature visual tile preview for each chat wallpaper mode ({@code Telegram},
     * {@code Gradient}, {@code Pattern}, {@code Photo}).
     */
    private static final class WallpaperThumbView extends View {
        private final String mode;
        private final ColorTokens tokens;
        private final AtmospherePack pack;
        private final boolean isDark;
        private final boolean amoled;
        private final Bitmap[] photoHolder;
        private final float d;
        private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint shapePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float cornerRadius = 0f;

        WallpaperThumbView(
                Context ctx,
                String mode,
                ColorTokens tokens,
                AtmospherePack pack,
                boolean isDark,
                boolean amoled,
                Bitmap[] photoHolder) {
            super(ctx);
            this.mode = mode;
            this.tokens = tokens;
            this.pack = pack;
            this.isDark = isDark;
            this.amoled = amoled;
            this.photoHolder = photoHolder;
            this.d = ctx.getResources().getDisplayMetrics().density;
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    int vw = view.getWidth();
                    int vh = view.getHeight();
                    if (vw > 0 && vh > 0) {
                        outline.setRoundRect(0, 0, vw, vh, Math.min(9f * d, Math.min(vw, vh) * 0.28f));
                    }
                }
            });
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            cornerRadius = Math.min(9f * d, Math.min(w, h) * 0.28f);
            Bitmap activePhoto = (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode) && photoHolder != null)
                    ? photoHolder[0] : null;
            String key = buildPreviewCacheKey(false, mode, w, h, isDark, amoled, tokens, pack, activePhoto);
            Bitmap cached = getCachedPreviewBitmap(key);
            if (cached != null) {
                canvas.drawBitmap(cached, 0f, 0f, bitmapPaint);
            } else {
                canvas.drawColor(resolvePlaceholderColor(mode, tokens, isDark, amoled));
                renderPreviewAsync(this, key, mode, w, h, tokens, pack, isDark, amoled, d, activePhoto);
            }

            // Subtle inner hairline frame so light thumbnails stay distinct against light tiles
            shapePaint.setStyle(Paint.Style.STROKE);
            shapePaint.setStrokeWidth(Math.max(1f, 0.75f * d));
            shapePaint.setColor(isDark ? 0x24FFFFFF : 0x180F172A);
            canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, cornerRadius, cornerRadius, shapePaint);
        }
    }

    /**
     * Live interactive chat wallpaper preview banner. Keeps the wallpaper layer separated from the
     * miniature chat bubbles so Android 12+ {@link RenderEffect} blur only blurs the wallpaper
     * while bubbles stay razor-sharp at native refresh rate.
     */
    private static final class WallpaperPreviewBanner extends FrameLayout {
        private final UiDesign.Palette palette;
        private final boolean isDark;
        private final boolean amoled;
        private final AtmospherePack pack;
        private final String chatMode;
        private final Bitmap[] chatPhotoHolder;
        private final float d;

        final FrameLayout backdropLayer;
        final View backdropView;
        private final View foregroundView;
        private final TextView statusPill;

        private int chatBlur;

        WallpaperPreviewBanner(
                Context ctx,
                UiDesign.Palette palette,
                Typeface mediumTf,
                boolean rtl,
                boolean isDark,
                boolean amoled,
                AtmospherePack pack,
                boolean showAtmBackdrop,
                String chatMode,
                int chatBlur,
                Bitmap[] chatPhotoHolder) {
            super(ctx);
            this.palette = palette;
            this.isDark = isDark;
            this.amoled = amoled;
            this.pack = pack;
            this.chatMode = chatMode;
            this.chatBlur = chatBlur;
            this.chatPhotoHolder = chatPhotoHolder;
            this.d = ctx.getResources().getDisplayMetrics().density;

            final float radius = AndroidHelpers.dp(ctx, palette.cardRadiusDp);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });

            this.backdropLayer = new FrameLayout(ctx);
            this.backdropView = new BackdropView(ctx);
            backdropLayer.addView(backdropView, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (showAtmBackdrop) {
                AtmosphereArtwork.AtmosphereBackdropView atmBackdrop =
                        new AtmosphereArtwork.AtmosphereBackdropView(ctx);
                atmBackdrop.setSceneAlpha(DesignLayerPolicy.resolveTelegramChatBackdropAlpha(isDark));
                atmBackdrop.configure(pack, !isDark);
                backdropLayer.addView(atmBackdrop, new LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            addView(backdropLayer, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            this.foregroundView = new ForegroundChromeView(ctx);
            addView(foregroundView, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            this.statusPill = new TextView(ctx);
            statusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            statusPill.setTypeface(mediumTf);
            statusPill.setSingleLine(true);
            statusPill.setEllipsize(TextUtils.TruncateAt.END);
            statusPill.setTextColor(palette.textPrimary);
            statusPill.setPadding(
                    AndroidHelpers.dp(ctx, 9), AndroidHelpers.dp(ctx, 3.5f),
                    AndroidHelpers.dp(ctx, 9), AndroidHelpers.dp(ctx, 3.5f));
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(AndroidHelpers.dp(ctx, 10));
            pillBg.setColor(ContrastGuard.withAlpha(
                    palette.light ? 0xFFFFFFFF : 0xFF0F141E, palette.light ? 216 : 196));
            pillBg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.75f)), palette.cardBorderTop);
            statusPill.setBackground(pillBg);

            LayoutParams pillLp = new LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | (rtl ? Gravity.LEFT : Gravity.RIGHT));
            int pm = AndroidHelpers.dp(ctx, 10);
            pillLp.setMargins(pm, pm, pm, pm);
            addView(statusPill, pillLp);

            // Crisp outer border overlay matching Design Studio cards
            View borderOverlay = new View(ctx);
            GradientDrawable borderBg = new GradientDrawable();
            borderBg.setColor(Color.TRANSPARENT);
            borderBg.setCornerRadius(radius);
            borderBg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.9f)), palette.cardBorderTop);
            borderOverlay.setBackground(borderBg);
            addView(borderOverlay, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            syncPreviewVisuals();
        }

        void setChatBlur(int blur) {
            if (this.chatBlur == blur) return;
            this.chatBlur = blur;
            syncPreviewVisuals(false);
        }

        private Bitmap activePhoto() {
            return chatPhotoHolder != null ? chatPhotoHolder[0] : null;
        }

        private void syncPreviewVisuals() {
            syncPreviewVisuals(true);
        }

        private void syncPreviewVisuals(boolean redrawLayers) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (chatBlur > 0) {
                    float blurPx = Math.max(1f, chatBlur * 0.65f * d);
                    backdropLayer.setRenderEffect(
                            RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP));
                } else {
                    backdropLayer.setRenderEffect(null);
                }
            }
            statusPill.setText(formatStatusPill());
            if (redrawLayers || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                backdropView.invalidate();
            }
            if (redrawLayers) {
                foregroundView.invalidate();
            }
        }

        private String formatStatusPill() {
            String baseLabel = labelForChatMode(chatMode);
            if (chatBlur > 0) {
                return baseLabel + " \u00B7 " + chatBlur + "px";
            }
            return baseLabel;
        }

        private static String labelForChatMode(String mode) {
            if (DesignConfig.WALLPAPER_MODE_GRADIENT.equals(mode)) {
                return Translator.get(Keys.DesignWallpaperGradient);
            }
            if (DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode)) {
                return Translator.get(Keys.DesignWallpaperPattern);
            }
            if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) {
                return Translator.get(Keys.DesignWallpaperPhoto);
            }
            return Translator.get(Keys.DesignChatWallpaperTelegram);
        }

        private final class BackdropView extends View {
            private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

            BackdropView(Context ctx) {
                super(ctx);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;

                Bitmap photo = DesignConfig.WALLPAPER_MODE_IMAGE.equals(chatMode) ? activePhoto() : null;
                String key = buildPreviewCacheKey(
                        true, chatMode, w, h, isDark, amoled, palette.tokens, pack, photo);
                Bitmap cached = getCachedPreviewBitmap(key);
                if (cached != null) {
                    canvas.drawBitmap(cached, 0f, 0f, bitmapPaint);
                } else {
                    canvas.drawColor(resolvePlaceholderColor(chatMode, palette.tokens, isDark, amoled));
                    renderPreviewAsync(this, key, chatMode, w, h, palette.tokens, pack, isDark, amoled, d, photo);
                }
            }
        }

        private final class ForegroundChromeView extends View {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF rect = new RectF();

            ForegroundChromeView(Context ctx) {
                super(ctx);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                int w = getWidth();
                int h = getHeight();
                if (w <= 0 || h <= 0) return;
                drawMiniChatChrome(canvas, w, h);
            }

            private void drawMiniChatChrome(Canvas canvas, int w, int h) {
                float padH = 14f * d;
                int inBubbleBg = isDark
                        ? (amoled ? 0xEE141820 : 0xEB202938)
                        : 0xF5FFFFFF;
                int outBubbleBg = isDark
                        ? ContrastGuard.blend(0xFF1A2232, palette.accentBlue, 0.42f)
                        : ContrastGuard.blend(0xFFFFFFFF, palette.accentBlue, 0.24f);
                int inLinePrimary = ContrastGuard.withAlpha(isDark ? 0xFFF1F5F9 : 0xFF0F172A, 120);
                int inLineMuted = ContrastGuard.withAlpha(isDark ? 0xFF94A3B8 : 0xFF64748B, 96);
                int outLinePrimary = ContrastGuard.withAlpha(isDark ? 0xFFFFFFFF : 0xFF0F172A, isDark ? 185 : 132);
                int outLineMuted = ContrastGuard.withAlpha(isDark ? 0xFFE2E8F0 : 0xFF334155, isDark ? 120 : 96);

                // Incoming message bubble (top-left)
                float inTop = 22f * d;
                float inW = Math.min(w * 0.56f, 184f * d);
                float inH = 38f * d;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(inBubbleBg);
                rect.set(padH, inTop, padH + inW, inTop + inH);
                canvas.drawRoundRect(rect, 12f * d, 12f * d, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, 0.7f * d));
                paint.setColor(isDark ? 0x1EFFFFFF : 0x140F172A);
                canvas.drawRoundRect(rect, 12f * d, 12f * d, paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(inLinePrimary);
                rect.set(padH + 10f * d, inTop + 10f * d, padH + inW - 22f * d, inTop + 16f * d);
                canvas.drawRoundRect(rect, 3f * d, 3f * d, paint);
                paint.setColor(inLineMuted);
                rect.set(padH + 10f * d, inTop + 21f * d, padH + inW * 0.56f, inTop + 26.5f * d);
                canvas.drawRoundRect(rect, 2.75f * d, 2.75f * d, paint);

                // Outgoing message bubble (middle-right)
                float outTop = inTop + inH + 10f * d;
                float outW = Math.min(w * 0.54f, 178f * d);
                float outH = 38f * d;
                float outLeft = w - padH - outW;
                paint.setColor(outBubbleBg);
                rect.set(outLeft, outTop, w - padH, outTop + outH);
                canvas.drawRoundRect(rect, 12f * d, 12f * d, paint);

                paint.setColor(outLinePrimary);
                rect.set(outLeft + 10f * d, outTop + 10f * d, w - padH - 18f * d, outTop + 16f * d);
                canvas.drawRoundRect(rect, 3f * d, 3f * d, paint);
                paint.setColor(outLineMuted);
                rect.set(outLeft + 10f * d, outTop + 21f * d, outLeft + outW * 0.52f, outTop + 26.5f * d);
                canvas.drawRoundRect(rect, 2.75f * d, 2.75f * d, paint);
                // Small accent read dot
                paint.setColor(isDark ? 0xCCFFFFFF : palette.accentBlue);
                canvas.drawCircle(w - padH - 11f * d, outTop + 26f * d, 2.6f * d, paint);

                // Bottom composer capsule
                float barH = 24f * d;
                float barTop = h - padH * 0.85f - barH;
                float sendSize = barH;
                paint.setColor(isDark ? (amoled ? 0xD812161E : 0xD81B2331) : 0xE8FFFFFF);
                rect.set(padH, barTop, w - padH - sendSize - 7f * d, barTop + barH);
                canvas.drawRoundRect(rect, barH * 0.5f, barH * 0.5f, paint);
                paint.setColor(inLineMuted);
                rect.set(padH + 12f * d, barTop + 9.5f * d, padH + 86f * d, barTop + 14.5f * d);
                canvas.drawRoundRect(rect, 2.5f * d, 2.5f * d, paint);

                paint.setColor(palette.accentBlue);
                canvas.drawCircle(w - padH - sendSize * 0.5f, barTop + sendSize * 0.5f, sendSize * 0.48f, paint);
            }
        }
    }
}
