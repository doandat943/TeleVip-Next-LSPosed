package com.magiii.televipnext.features.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiFilePicker;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;

/**
 * Per-chat wallpaper selector sheet launched from {@code ChatActivity}'s overflow menu.
 * Lets users override any individual chat or dark-themed group with an ambient mesh gradient,
 * procedural pattern, or custom photo from storage, applied live onto {@code ThemeDelegate}.
 */
public final class PerChatWallpaperSheet {

    private PerChatWallpaperSheet() {}

    public static void show(Object chatActivityObj, int account, long dialogId) {
        Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || dialogId == 0L) return;

        try {
            final UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            final boolean rtl = Translator.isRtl();
            final Handler mainHandler = new Handler(Looper.getMainLooper());
            final Runnable[] hideToastHolder = new Runnable[1];

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity,
                    p,
                    mediumTf,
                    Translator.get(Keys.PerChatWallpaperTitle),
                    Translator.get(Keys.PerChatWallpaperSubtitle),
                    0.72f,
                    520);
            final TextView toastView = sheet.attachToastOverlay();
            final LinearLayout content = sheet.content;

            final LinearLayout modeCard = UiSheetComponents.createCard(activity, p);
            final Runnable[] rebind = new Runnable[1];
            rebind[0] = () -> {
                modeCard.removeAllViews();
                ChatWallpaperConfig.ChatOverride cur = ChatWallpaperConfig.getOverride(account, dialogId);
                final int[] selectedIdx = {resolveModeIndex(cur != null ? cur.mode : null)};
                String[] modeLabels = {
                        Translator.get(Keys.PerChatWallpaperDefault),
                        Translator.get(Keys.DesignChatWallpaperGradient),
                        Translator.get(Keys.DesignChatWallpaperPattern),
                        Translator.get(Keys.DesignChatWallpaperImage)
                };

                final Runnable pickPhoto = () -> UiFilePicker.openDocument(activity, "image/*", null, uri -> {
                    if (uri == null) return;
                    MessageStorage.getStorage().post(() -> {
                        boolean saved = ChatWallpaperEngine.savePerChatWallpaperFromUri(
                                activity, account, dialogId, uri);
                        activity.runOnUiThread(() -> {
                            if (activity.isFinishing()) return;
                            if (!saved) {
                                UiBottomSheet.showToast(
                                        toastView, mainHandler, hideToastHolder,
                                        Translator.get(Keys.DesignChatWallpaperFailedToast));
                                return;
                            }
                            ChatWallpaperConfig.setImageOverride(account, dialogId);
                            ChatWallpaperEngine.applyLiveToChatActivity(chatActivityObj);
                            UiBottomSheet.showToast(
                                    toastView, mainHandler, hideToastHolder,
                                    Translator.get(Keys.DesignChatWallpaperSavedToast));
                            rebind[0].run();
                        });
                    });
                });

                UiSheetComponents.addChipSelectorRow(
                        activity, p, mediumTf, rtl, modeCard,
                        Translator.get(Keys.DesignChatWallpaperMode),
                        modeLabels,
                        () -> selectedIdx[0],
                        idx -> {
                            selectedIdx[0] = idx;
                            if (idx == 0) {
                                ChatWallpaperConfig.clearOverride(account, dialogId);
                                ChatWallpaperEngine.clearPerChatWallpaper(activity, account, dialogId);
                                ChatWallpaperEngine.applyLiveToChatActivity(chatActivityObj);
                                rebind[0].run();
                            } else if (idx == 1) {
                                ChatWallpaperConfig.setOverride(
                                        account, dialogId, DesignConfig.WALLPAPER_MODE_GRADIENT);
                                ChatWallpaperEngine.applyLiveToChatActivity(chatActivityObj);
                                rebind[0].run();
                            } else if (idx == 2) {
                                ChatWallpaperConfig.setOverride(
                                        account, dialogId, DesignConfig.WALLPAPER_MODE_PATTERN);
                                ChatWallpaperEngine.applyLiveToChatActivity(chatActivityObj);
                                rebind[0].run();
                            } else if (idx == 3) {
                                if (!ChatWallpaperEngine.hasPerChatWallpaper(activity, account, dialogId)) {
                                    pickPhoto.run();
                                } else {
                                    ChatWallpaperConfig.setOverride(
                                            account, dialogId, DesignConfig.WALLPAPER_MODE_IMAGE);
                                    ChatWallpaperEngine.applyLiveToChatActivity(chatActivityObj);
                                    rebind[0].run();
                                }
                            }
                        },
                        false);

                if (cur != null && DesignConfig.WALLPAPER_MODE_IMAGE.equals(cur.mode)) {
                    UiSheetComponents.addActionRow(
                            activity, p, mediumTf, rtl, modeCard,
                            Translator.get(Keys.PerChatWallpaperPickPhoto),
                            p.tokens.accentText,
                            true,
                            pickPhoto);
                }

                if (cur != null) {
                    UiSheetComponents.addActionRow(
                            activity, p, mediumTf, rtl, modeCard,
                            Translator.get(Keys.PerChatWallpaperReset),
                            0xFFEF4444,
                            true,
                            () -> {
                                ChatWallpaperConfig.clearOverride(account, dialogId);
                                ChatWallpaperEngine.clearPerChatWallpaper(activity, account, dialogId);
                                ChatWallpaperEngine.applyLiveToChatActivity(chatActivityObj);
                                rebind[0].run();
                            });
                }

                TextView statusTv = new TextView(activity);
                statusTv.setText(cur != null
                        ? Translator.get(Keys.PerChatWallpaperActiveBadge)
                        : Translator.get(Keys.PerChatWallpaperDefault));
                statusTv.setTextColor(p.textSecondary);
                statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                statusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                LinearLayout.LayoutParams sLp = UiSheetComponents.matchWrap();
                sLp.setMargins(
                        UiSheetComponents.dp(activity, 16),
                        0,
                        UiSheetComponents.dp(activity, 16),
                        UiSheetComponents.dp(activity, 12));
                modeCard.addView(statusTv, sLp);
            };

            rebind[0].run();
            content.addView(modeCard, UiSheetComponents.matchWrap());
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int resolveModeIndex(String mode) {
        if (DesignConfig.WALLPAPER_MODE_GRADIENT.equals(mode)) return 1;
        if (DesignConfig.WALLPAPER_MODE_PATTERN.equals(mode)) return 2;
        if (DesignConfig.WALLPAPER_MODE_IMAGE.equals(mode)) return 3;
        return 0;
    }

    public static String badgeLabelForChat(Context ctx, int account, long dialogId) {
        return ChatWallpaperConfig.getOverride(account, dialogId) != null
                ? Translator.get(Keys.PerChatWallpaperActiveBadge)
                : null;
    }
}
