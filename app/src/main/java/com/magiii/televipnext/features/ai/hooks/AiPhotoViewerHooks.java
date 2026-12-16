package com.magiii.televipnext.features.ai.hooks;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.media.AiImagePreprocessor;
import com.magiii.televipnext.features.menus.PopupMenuStyler;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.features.ai.ui.AiResponseSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.PhotoViewer;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Vision &amp; OCR integration across both chat message menus and full-screen {@code PhotoViewer}:
 * <ul>
 *     <li>Registers {@link AiImagePreprocessor} as {@link AiMessageMenuHooks.VisionAttachmentExtractor}
 *         so tapping AI Actions on any photo offers instant OCR, Image Translation, and Explanation.</li>
 *     <li>Hooks {@code PhotoViewer#setIsAboutToSwitchToIndex} (4-arg method proven across 21 clients)
 *         to attach a native-styled {@code AI Actions} menu row inside PhotoViewer's 3-dot overflow
 *         menu (mirroring {@code Save to Gallery} typography, icon, ripple, and popup dismissal)
 *         for full-screen OCR / Translate Image / Explain Image routed to {@link AiTaskSlot#VISION_OCR}.</li>
 * </ul>
 */
public final class AiPhotoViewerHooks {

    private static final String AI_BUTTON_TAG = "televipnext_ai_vision_btn";
    private static final String AI_DIVIDER_TAG = "televip_ai_photo_divider";

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tv-ai-vision");
        t.setDaemon(true);
        return t;
    });
    private static volatile boolean initialized = false;

    private AiPhotoViewerHooks() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        try {
            registerMessageMenuVisionExtractor();
            hookPhotoViewer();
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void registerMessageMenuVisionExtractor() {
        AiMessageMenuHooks.setVisionExtractor(new AiMessageMenuHooks.VisionAttachmentExtractor() {
            @Override
            public boolean hasInspectableImage(Object rawMessageObject) {
                int acc = UserConfig.getSelectedAccount();
                return AiImagePreprocessor.resolveImageFileForMessage(rawMessageObject, acc) != null;
            }

            @Override
            public AiMessageMenuHooks.ImagePayload extractBase64(Object rawMessageObject, int account) {
                File f = AiImagePreprocessor.resolveImageFileForMessage(rawMessageObject, account);
                return AiImagePreprocessor.encodeFileToBase64Jpeg(f);
            }
        });
    }

    private static void hookPhotoViewer() {
        Class<?> pvCls = ClassLoad.getClass(ClassNames.PHOTO_VIEWER, Utils.classLoader, false);
        if (pvCls == null) return;

        XposedCompat.hookAllMethods(
                pvCls,
                Obfuscate.getMethodName("PhotoViewer", "setIsAboutToSwitchToIndex"),
                new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        if (param.args == null || param.args.length != 4) return;
                        try {
                            syncPhotoViewerAiButton(param.thisObject);
                        } catch (Throwable t) {
                            Logger.e(t);
                        }
                    }
                });
    }

    private static void syncPhotoViewerAiButton(Object rawPhotoViewer) {
        if (rawPhotoViewer == null) return;
        PhotoViewer pv = new PhotoViewer(rawPhotoViewer);
        View galleryBtn = pv.getGalleryButton();
        if (galleryBtn == null || !(galleryBtn.getParent() instanceof ViewGroup)) return;

        ViewGroup parent = (ViewGroup) galleryBtn.getParent();
        View existing = parent.findViewWithTag(AI_BUTTON_TAG);
        View existingDivider = parent.findViewWithTag(AI_DIVIDER_TAG);

        if (!AiConfig.isConfigured()) {
            if (existing != null) existing.setVisibility(View.GONE);
            if (existingDivider != null) existingDivider.setVisibility(View.GONE);
            return;
        }

        int account = UserConfig.getSelectedAccount();
        Object rawMsgObj = findCurrentMessageObject(rawPhotoViewer);
        String fallbackPath = rawMsgObj == null ? findCurrentLocalImagePathString(rawPhotoViewer) : null;

        long dialogId = 0L;
        if (rawMsgObj != null) {
            try {
                dialogId = new MessageObject(rawMsgObj).getDialogId();
            } catch (Throwable t) {
                Logger.w("AiPhotoViewerHooks: failed to read dialogId from MessageObject: " + t.getMessage());
            }
        }

        boolean hasCandidateImage = rawMsgObj != null || fallbackPath != null;
        if (!hasCandidateImage || isPhotoViewerPrivacyBlocked(account, dialogId)) {
            if (existing != null) existing.setVisibility(View.GONE);
            if (existingDivider != null) existingDivider.setVisibility(View.GONE);
            return;
        }

        View aiItem;
        if (existing != null) {
            aiItem = existing;
            aiItem.setVisibility(View.VISIBLE);
            if (existingDivider != null) existingDivider.setVisibility(View.VISIBLE);
            TextView labelTv = aiItem.findViewWithTag(AI_LABEL_TAG);
            if (labelTv != null) {
                labelTv.setText(Translator.get(Keys.AiMessageMenuTitle));
            }
        } else if (parent instanceof LinearLayout
                && ((LinearLayout) parent).getOrientation() == LinearLayout.VERTICAL) {
            // galleryButton lives inside PhotoViewer's 3-dot ActionBarPopupWindowLayout vertical list;
            // render a full-width native-styled overflow menu row matching Save to Gallery / Delete.
            LinearLayout verticalParent = (LinearLayout) parent;
            if (existingDivider == null && PopupMenuStyler.hasVisibleChildNeedingGapBefore(verticalParent)) {
                View gap = PopupMenuStyler.createNativeGapView(galleryBtn);
                if (gap != null) {
                    gap.setTag(AI_DIVIDER_TAG);
                    verticalParent.addView(gap, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(galleryBtn.getContext(), 8)));
                }
            } else if (existingDivider != null) {
                existingDivider.setVisibility(View.VISIBLE);
            }
            aiItem = buildNativeMenuSubItem(galleryBtn.getContext(), galleryBtn);
            int rowHeight = resolveRowHeight(galleryBtn.getContext(), galleryBtn);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowHeight);
            verticalParent.addView(aiItem, lp);
        } else {
            aiItem = buildPhotoViewerPill(galleryBtn.getContext());
            if (parent instanceof LinearLayout) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, AndroidHelpers.dp(galleryBtn.getContext(), 32));
                lp.gravity = Gravity.CENTER_VERTICAL;
                lp.leftMargin = AndroidHelpers.dp(galleryBtn.getContext(), 6);
                lp.rightMargin = AndroidHelpers.dp(galleryBtn.getContext(), 6);
                parent.addView(aiItem, lp);
            } else {
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, AndroidHelpers.dp(galleryBtn.getContext(), 32));
                lp.gravity = Gravity.TOP | Gravity.END;
                lp.topMargin = AndroidHelpers.dp(galleryBtn.getContext(), 54);
                lp.rightMargin = AndroidHelpers.dp(galleryBtn.getContext(), 14);
                parent.addView(aiItem, lp);
            }
        }

        final Object targetMsgObj = rawMsgObj;
        final String targetFallbackPath = fallbackPath;
        final long targetDid = dialogId;
        final int targetAcc = account;
        final String caption = rawMsgObj != null
                ? AiMessageMenuHooks.extractMessageText(new MessageObject(rawMsgObj)) : "";

        aiItem.setOnClickListener(v -> {
            dismissPhotoViewerPopup(rawPhotoViewer);
            launchPhotoVisionSheet(targetMsgObj, targetFallbackPath, targetAcc, targetDid, caption);
        });
    }

    /**
     * Enforces {@link com.magiii.televipnext.core.privacy.PrivacyContext} cleanly for PhotoViewer, failing CLOSED for cloud vision
     * models when {@code dialogId == 0L} (unresolvable chat context) while Secret/Hidden chat
     * privacy guards are enabled.
     */
    static boolean isPhotoViewerPrivacyBlocked(int account, long dialogId) {
        return com.magiii.televipnext.core.privacy.PrivacyContext.isExternalAiBlockedForModel(
                account, dialogId, AiTaskSlot.VISION_OCR, true);
    }

    private static void launchPhotoVisionSheet(
            Object rawMsgObj, String fallbackPath, int account, long dialogId, String caption) {
        Activity act = Utils.getCurrentActivity();
        if (act == null || act.isFinishing()) return;
        if (isPhotoViewerPrivacyBlocked(account, dialogId)) {
            Toast.makeText(act, Translator.get(Keys.AiCatchupPrivacyBlocked), Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(act, Translator.get(Keys.AiVisionPreparing), Toast.LENGTH_SHORT).show();

        final WeakReference<Activity> actRef = new WeakReference<>(act);
        EXECUTOR.execute(() -> {
            File imageFile = rawMsgObj != null
                    ? AiImagePreprocessor.resolveImageFileForMessage(rawMsgObj, account)
                    : (fallbackPath != null ? new File(fallbackPath) : null);
            AiMessageMenuHooks.ImagePayload payload = (imageFile != null && imageFile.isFile() && imageFile.length() > 0L)
                    ? AiImagePreprocessor.encodeFileToBase64Jpeg(imageFile)
                    : null;
            if (payload == null || payload.base64 == null || payload.base64.isEmpty()) {
                MainThread.post(() -> {
                    Activity a = actRef.get();
                    if (a != null && !a.isFinishing()) {
                        Toast.makeText(a, Translator.get(Keys.AiVisionReadFailed), Toast.LENGTH_SHORT).show();
                    }
                });
                return;
            }

            String lang = AiModelUtil.resolvePreferredLanguageName();
            String translateLang = AiModelUtil.resolveLanguageDisplayName(
                    com.magiii.televipnext.features.translator.TranslatorConfig.getState().targetLangOverride);
            AiAction ocrBuiltin = AiActionRegistry.findById(AiActionRegistry.ID_OCR);
            AiAction explainBuiltin = AiActionRegistry.findById(AiActionRegistry.ID_EXPLAIN_IMAGE);

            AiResponseSheet.ActionOption optOcr = new AiResponseSheet.ActionOption(
                    "vision_ocr",
                    Translator.get(Keys.AiVisionOcrAction),
                    ocrBuiltin != null ? ocrBuiltin.systemPrompt
                            : "Extract all visible text from the attached image verbatim.",
                    AiTaskSlot.VISION_OCR);
            AiResponseSheet.ActionOption optTranslate = new AiResponseSheet.ActionOption(
                    "vision_translate",
                    Translator.get(Keys.AiVisionTranslateAction),
                    "Extract all visible text from this image and translate it cleanly into " + translateLang
                            + ", preserving layout and headings. Output ONLY the translated text.",
                    AiTaskSlot.VISION_OCR);
            AiResponseSheet.ActionOption optExplain = new AiResponseSheet.ActionOption(
                    "vision_explain",
                    Translator.get(Keys.AiVisionExplainAction),
                    explainBuiltin != null
                            ? explainBuiltin.systemPrompt.replace("{{lang}}", lang)
                            : ("Explain clearly what is shown in this image in " + lang + "."),
                    AiTaskSlot.VISION_OCR);

            List<AiResponseSheet.ActionOption> opts = Arrays.asList(optOcr, optTranslate, optExplain);
            String safeCaption = (caption != null && !caption.isEmpty())
                    ? AiActionRegistry.wrapUntrustedData(caption) : "";
            String captionNote = !safeCaption.isEmpty() ? ("\nCaption:\n" + safeCaption) : "";

            MainThread.post(() -> {
                Activity a = actRef.get();
                if (a == null || a.isFinishing()) return;
                AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                        .title(Translator.get(Keys.AiVisionOcrAction))
                        .taskSlot(AiTaskSlot.VISION_OCR)
                        .systemPrompt(optOcr.systemPrompt)
                        .addContextAttachment(new AiResponseSheet.ContextAttachment(
                                Translator.get(Keys.AiContextChipPhoto),
                                caption != null ? caption : "", false))
                        .addMessage(AiMessage.userWithImage(
                                "Extract all visible text from this image." + captionNote,
                                payload.base64, payload.mimeType))
                        .account(account)
                        .dialogId(dialogId)
                        .switchableActions(opts, optOcr.id, opt -> {
                            if ("vision_translate".equals(opt.id)) {
                                return "Translate all text in this image into " + translateLang + "." + captionNote;
                            }
                            if ("vision_explain".equals(opt.id)) {
                                return "Explain what is shown in this image." + captionNote;
                            }
                            return "Extract all visible text from this image." + captionNote;
                        })
                        .build();
                AiResponseSheet.show(a, spec);
            });
        });
    }

    private static final String AI_LABEL_TAG = "televipnext_ai_vision_label";

    private static View buildNativeMenuSubItem(Context ctx, View templateRow) {
        TextView sampleTv = findFirstTextView(templateRow);
        int textColor = sampleTv != null ? sampleTv.getCurrentTextColor() : Color.WHITE;
        float textSizePx = sampleTv != null && sampleTv.getTextSize() > 0f
                ? sampleTv.getTextSize()
                : TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, ctx.getResources().getDisplayMetrics());
        Typeface tf = sampleTv != null && sampleTv.getTypeface() != null
                ? sampleTv.getTypeface() : Typeface.DEFAULT;

        int padLeft = templateRow != null && templateRow.getPaddingLeft() > 0
                ? templateRow.getPaddingLeft() : AndroidHelpers.dp(ctx, 18);
        int padRight = templateRow != null && templateRow.getPaddingRight() > 0
                ? templateRow.getPaddingRight() : AndroidHelpers.dp(ctx, 18);
        int rowHeight = resolveRowHeight(ctx, templateRow);
        boolean rtl = Translator.isRtl()
                || (templateRow != null && templateRow.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL);

        double lum = 0.299 * Color.red(textColor) + 0.587 * Color.green(textColor) + 0.114 * Color.blue(textColor);
        int rippleColor = lum > 128.0 ? 0x22FFFFFF : 0x1A000000;

        LinearLayout row = new LinearLayout(ctx);
        row.setTag(AI_BUTTON_TAG);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(padLeft, 0, padRight, 0);
        row.setMinimumHeight(rowHeight);
        row.setMinimumWidth(AndroidHelpers.dp(ctx, 196));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackground(UiDesign.createRowRipple(rippleColor));

        ImageView iconView = new ImageView(ctx);
        iconView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        Drawable iconDrawable = resolveNativeMenuIcon(ctx, textColor);
        iconView.setImageDrawable(iconDrawable);
        int iconSize = AndroidHelpers.dp(ctx, 24);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconSize, iconSize);

        TextView labelTv = new TextView(ctx);
        labelTv.setTag(AI_LABEL_TAG);
        labelTv.setText(Translator.get(Keys.AiMessageMenuTitle));
        labelTv.setTextColor(textColor);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSizePx);
        labelTv.setTypeface(tf);
        labelTv.setSingleLine(true);
        labelTv.setEllipsize(TextUtils.TruncateAt.END);
        labelTv.setGravity(Gravity.CENTER_VERTICAL | (rtl ? Gravity.RIGHT : Gravity.LEFT));
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);

        int iconGap = AndroidHelpers.dp(ctx, 18);
        if (rtl) {
            iconLp.leftMargin = iconGap;
            row.addView(labelTv, labelLp);
            row.addView(iconView, iconLp);
        } else {
            iconLp.rightMargin = iconGap;
            row.addView(iconView, iconLp);
            row.addView(labelTv, labelLp);
        }
        return row;
    }

    private static Drawable resolveNativeMenuIcon(Context ctx, int tintColor) {
        try {
            int resId = TelegramDrawableResolver.resolveDrawableId("msg_stars", "msg_bot", "msg_translate");
            if (resId != 0) {
                Drawable d = ctx.getDrawable(resId);
                if (d != null) {
                    Drawable mut = d.mutate();
                    mut.setColorFilter(tintColor, PorterDuff.Mode.SRC_IN);
                    return mut;
                }
            }
        } catch (Throwable ignored) {}
        return UiVectorIcons.iconDrawable(UiVectorIcons.ICON_SPARKLES, tintColor);
    }

    private static int resolveRowHeight(Context ctx, View templateRow) {
        if (templateRow != null) {
            ViewGroup.LayoutParams lp = templateRow.getLayoutParams();
            if (lp != null && lp.height >= AndroidHelpers.dp(ctx, 40)) {
                return lp.height;
            }
            if (templateRow.getMinimumHeight() >= AndroidHelpers.dp(ctx, 40)) {
                return templateRow.getMinimumHeight();
            }
        }
        return AndroidHelpers.dp(ctx, 48);
    }

    private static TextView findFirstTextView(View v) {
        if (v instanceof TextView) return (TextView) v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                TextView found = findFirstTextView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void dismissPhotoViewerPopup(Object rawPhotoViewer) {
        if (rawPhotoViewer == null) return;
        try {
            Class<?> menuItemCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ITEM, Utils.classLoader, false);
            for (Class<?> c = rawPhotoViewer.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(rawPhotoViewer);
                        if (val == null) continue;
                        if (val instanceof PopupWindow) {
                            PopupWindow pw = (PopupWindow) val;
                            if (pw.isShowing()) pw.dismiss();
                        } else if (menuItemCls != null && menuItemCls.isInstance(val)) {
                            dismissNestedPopupWindows(val);
                        }
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void dismissNestedPopupWindows(Object obj) {
        if (obj == null) return;
        for (Class<?> c = obj.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!PopupWindow.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object v = f.get(obj);
                    if (v instanceof PopupWindow && ((PopupWindow) v).isShowing()) {
                        ((PopupWindow) v).dismiss();
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    private static TextView buildPhotoViewerPill(Context ctx) {
        TextView btn = new TextView(ctx);
        btn.setTag(AI_BUTTON_TAG);
        btn.setText("AI");
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(AndroidHelpers.mediumBoldTypeface());
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(AndroidHelpers.dp(ctx, 12), 0, AndroidHelpers.dp(ctx, 12), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB81E293B);
        bg.setCornerRadius(AndroidHelpers.dp(ctx, 16));
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 1)), 0x55FFFFFF);
        btn.setBackground(bg);
        return btn;
    }

    private static Object findCurrentMessageObject(Object rawPhotoViewer) {
        Class<?> msgObjCls = ClassLoad.getClass(ClassNames.MESSAGE_OBJECT, Utils.classLoader, false);
        if (msgObjCls == null) return null;
        Object mapped = MappedReflect.getObject(rawPhotoViewer, "PhotoViewer", "currentMessageObject");
        if (mapped != null && msgObjCls.isInstance(mapped)) {
            return mapped;
        }
        try {
            // Check named field first, then scan fields of type MessageObject
            for (Class<?> c = rawPhotoViewer.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (msgObjCls.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        Object v = f.get(rawPhotoViewer);
                        if (v != null && msgObjCls.isInstance(v)) {
                            if ("currentMessageObject".equals(f.getName())) return v;
                        }
                    }
                }
            }
            for (Class<?> c = rawPhotoViewer.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    if (f.getType() == msgObjCls) {
                        f.setAccessible(true);
                        Object v = f.get(rawPhotoViewer);
                        if (v != null) return v;
                    }
                }
            }
        } catch (Throwable t) {
            Logger.w("AiPhotoViewerHooks: findCurrentMessageObject failed: " + t.getMessage());
        }
        return null;
    }

    private static String findCurrentLocalImagePathString(Object rawPhotoViewer) {
        try {
            for (Field f : rawPhotoViewer.getClass().getDeclaredFields()) {
                if (f.getType() == String.class) {
                    f.setAccessible(true);
                    Object v = f.get(rawPhotoViewer);
                    if (v instanceof String) {
                        String s = (String) v;
                        if (s.startsWith("/") && AiImagePreprocessor.isSupportedImagePath(s)) {
                            return s;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

}
