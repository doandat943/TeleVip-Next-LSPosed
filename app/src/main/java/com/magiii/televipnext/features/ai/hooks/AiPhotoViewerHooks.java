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

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.ai.actions.AiAction;
import com.magiii.televipnext.features.ai.actions.AiActionRegistry;
import com.magiii.televipnext.features.ai.core.AiConfig;
import com.magiii.televipnext.features.ai.core.AiExecutors;
import com.magiii.televipnext.features.ai.core.AiMessage;
import com.magiii.televipnext.features.ai.core.AiModelUtil;
import com.magiii.televipnext.features.ai.core.AiTaskSlot;
import com.magiii.televipnext.features.ai.media.AiImagePreprocessor;
import com.magiii.televipnext.features.ai.media.AiImagePreprocessor.ImagePayload;
import com.magiii.televipnext.features.ai.media.AiMediaResolver;
import com.magiii.televipnext.features.ai.ui.AiResponseSheet;
import com.magiii.televipnext.features.menus.PopupMenuStyler;
import com.magiii.televipnext.features.translator.ChatTranslatePrefs;
import com.magiii.televipnext.features.translator.TranslatorConfig;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.telegram.virtuals.actionbar.TelegramDrawableResolver;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.ui.PhotoViewer;
import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.xposed.XposedCompat;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Vision &amp; OCR integration for full-screen {@code PhotoViewer}: hooks
 * {@code PhotoViewer#setIsAboutToSwitchToIndex} (4-arg method proven across 21 clients) to attach a
 * native-styled {@code AI Actions} menu row inside PhotoViewer's 3-dot overflow menu for full-screen
 * OCR / Translate Image / Explain Image routed to {@link AiTaskSlot#VISION_OCR}.
 */
public final class AiPhotoViewerHooks {

    private static final String AI_BUTTON_TAG = "televipnext_ai_vision_btn";
    private static final String AI_DIVIDER_TAG = "televip_ai_photo_divider";
    private static final String AI_LABEL_TAG = "televipnext_ai_vision_label";

    private static final Map<Class<?>, List<Field>> POPUP_CANDIDATE_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Field[]> MSG_OBJ_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Field[]> STRING_FIELDS_CACHE = new ConcurrentHashMap<>();
    private static volatile boolean initialized = false;

    private AiPhotoViewerHooks() {}

    public static void init() {
        if (initialized) return;
        hookPhotoViewer();
        initialized = true;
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
        long dialogId = rawMsgObj != null ? new MessageObject(rawMsgObj).getDialogId() : 0L;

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
            int rowHeight = resolveRowHeight(galleryBtn.getContext(), galleryBtn);
            aiItem = buildNativeMenuSubItem(galleryBtn.getContext(), galleryBtn, rowHeight);
            verticalParent.addView(aiItem, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, rowHeight));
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
        final String caption = rawMsgObj != null ? MessageObject.extractText(rawMsgObj) : "";

        aiItem.setOnClickListener(v -> {
            dismissPhotoViewerPopup(rawPhotoViewer);
            launchPhotoVisionSheet(targetMsgObj, targetFallbackPath, targetAcc, targetDid, caption);
        });
    }

    /**
     * Enforces {@link PrivacyContext} cleanly for PhotoViewer, failing closed for cloud vision
     * models when {@code dialogId == 0L} while Secret/Hidden chat privacy guards are enabled.
     */
    static boolean isPhotoViewerPrivacyBlocked(int account, long dialogId) {
        return PrivacyContext.isExternalAiBlockedForModel(account, dialogId, AiTaskSlot.VISION_OCR, true);
    }

    private static void launchPhotoVisionSheet(
            Object rawMsgObj, String fallbackPath, int account, long dialogId, String caption) {
        Activity act = Utils.getCurrentActivity();
        if (act == null || act.isFinishing()) return;
        if (isPhotoViewerPrivacyBlocked(account, dialogId)) {
            AndroidHelpers.showToast(act, Translator.get(Keys.AiCatchupPrivacyBlocked));
            return;
        }
        AndroidHelpers.showToast(act, Translator.get(Keys.AiVisionPreparing));

        final WeakReference<Activity> actRef = new WeakReference<>(act);
        AiExecutors.io().execute(() -> {
            File imageFile = rawMsgObj != null
                    ? AiImagePreprocessor.resolveImageFileForMessage(rawMsgObj, account)
                    : (fallbackPath != null ? new File(fallbackPath) : null);
            ImagePayload payload = imageFile != null
                    ? AiImagePreprocessor.encodeFileToBase64Jpeg(imageFile)
                    : null;
            if (payload == null || payload.base64 == null || payload.base64.isEmpty()) {
                AndroidHelpers.showToast(actRef.get(), Translator.get(Keys.AiVisionReadFailed));
                return;
            }

            String lang = AiModelUtil.resolvePreferredLanguageName();
            String translateLangCode = ChatTranslatePrefs.resolveIncomingLang(
                    account, dialogId, TranslatorConfig.getState());
            String translateLang = TranslatorConfig.resolveLanguagePromptName(translateLangCode);
            Map<String, String> vars = new LinkedHashMap<>();
            vars.put("text", caption != null ? caption : "");
            vars.put("lang", lang);
            vars.put("tone", "clear and accurate");

            String safeCaption = (caption != null && !caption.isEmpty())
                    ? AiModelUtil.wrapUntrustedData(caption) : "";
            String captionNote = !safeCaption.isEmpty() ? ("\nCaption:\n" + safeCaption) : "";

            List<AiResponseSheet.ActionOption> opts = new ArrayList<>();
            Map<String, String> userPromptsById = new LinkedHashMap<>();
            List<AiAction> mediaActions = AiActionRegistry.getEnabledActionsForScope(AiAction.SCOPE_MEDIA);
            boolean insertedTranslate = false;
            for (AiAction action : mediaActions) {
                AiActionRegistry.RenderedPrompt rendered = AiActionRegistry.renderAction(action, vars);
                opts.add(new AiResponseSheet.ActionOption(
                        action.id,
                        AiActionRegistry.getDisplayTitle(action),
                        AiActionRegistry.getDisplayDescription(action),
                        rendered.systemPrompt,
                        action.resolveTaskSlot(),
                        action.supportsWebSearch));
                userPromptsById.put(action.id, rendered.userPrompt);
                if (AiActionRegistry.ID_OCR.equals(action.id)) {
                    opts.add(buildTranslateImageOption(translateLang));
                    userPromptsById.put("vision_translate",
                            "Translate all text in this image into " + translateLang + "." + captionNote);
                    insertedTranslate = true;
                }
            }
            if (!insertedTranslate) {
                opts.add(buildTranslateImageOption(translateLang));
                userPromptsById.put("vision_translate",
                        "Translate all text in this image into " + translateLang + "." + captionNote);
            }

            AiResponseSheet.ActionOption initialOpt = opts.get(0);
            String initialPrompt = userPromptsById.getOrDefault(
                    initialOpt.id, "Extract all visible text from this image." + captionNote);

            MainThread.post(() -> {
                Activity a = actRef.get();
                if (a == null || a.isFinishing()) return;
                AiResponseSheet.LaunchSpec spec = AiResponseSheet.LaunchSpec.builder()
                        .title(initialOpt.title)
                        .taskSlot(initialOpt.taskSlot)
                        .systemPrompt(initialOpt.systemPrompt)
                        .addContextAttachment(new AiResponseSheet.ContextAttachment(
                                Translator.get(Keys.AiContextChipPhoto),
                                caption != null ? caption : "", false))
                        .addMessage(AiMessage.userWithImage(initialPrompt, payload.base64, payload.mimeType))
                        .account(account)
                        .dialogId(dialogId)
                        .switchableActions(opts, initialOpt.id, opt -> userPromptsById.getOrDefault(
                                opt.id, "Extract all visible text from this image." + captionNote))
                        .build();
                AiResponseSheet.show(a, spec);
            });
        });
    }

    private static AiResponseSheet.ActionOption buildTranslateImageOption(String translateLang) {
        return new AiResponseSheet.ActionOption(
                "vision_translate",
                Translator.get(Keys.AiVisionTranslateAction),
                "Extract all visible text from this image and translate it cleanly into " + translateLang
                        + ", preserving layout and headings. Output ONLY the translated text.",
                AiTaskSlot.VISION_OCR);
    }

    private static View buildNativeMenuSubItem(Context ctx, View templateRow, int rowHeight) {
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
        iconView.setImageDrawable(resolveNativeMenuIcon(ctx, textColor));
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
        Class<?> menuItemCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ITEM, Utils.classLoader, false);
        for (Field f : getPopupCandidateFields(rawPhotoViewer.getClass(), menuItemCls)) {
            try {
                Object val = f.get(rawPhotoViewer);
                if (val instanceof PopupWindow) {
                    PopupWindow pw = (PopupWindow) val;
                    if (pw.isShowing()) pw.dismiss();
                } else if (val != null && menuItemCls != null && menuItemCls.isInstance(val)) {
                    for (Field nested : getPopupCandidateFields(val.getClass(), null)) {
                        Object pv = nested.get(val);
                        if (pv instanceof PopupWindow && ((PopupWindow) pv).isShowing()) {
                            ((PopupWindow) pv).dismiss();
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private static List<Field> getPopupCandidateFields(Class<?> cls, Class<?> menuItemCls) {
        return POPUP_CANDIDATE_FIELDS.computeIfAbsent(cls, target -> {
            List<Field> fields = new ArrayList<>();
            for (Class<?> c = target; c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    Class<?> t = f.getType();
                    if (PopupWindow.class.isAssignableFrom(t)
                            || (menuItemCls != null && menuItemCls.isAssignableFrom(t))) {
                        f.setAccessible(true);
                        fields.add(f);
                    }
                }
            }
            return fields;
        });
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
            Class<?> cls = rawPhotoViewer.getClass();
            Field[] fields = MSG_OBJ_FIELDS_CACHE.get(cls);
            if (fields == null) {
                List<Field> found = new ArrayList<>();
                for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
                    for (Field f : c.getDeclaredFields()) {
                        if (f.getType() == msgObjCls) {
                            f.setAccessible(true);
                            found.add(f);
                        }
                    }
                }
                fields = found.toArray(new Field[0]);
                MSG_OBJ_FIELDS_CACHE.put(cls, fields);
            }
            for (Field f : fields) {
                Object v = f.get(rawPhotoViewer);
                if (v != null) return v;
            }
        } catch (Throwable t) {
            Logger.w("AiPhotoViewerHooks: findCurrentMessageObject failed: " + t.getMessage());
        }
        return null;
    }

    private static String findCurrentLocalImagePathString(Object rawPhotoViewer) {
        try {
            Class<?> cls = rawPhotoViewer.getClass();
            Field[] fields = STRING_FIELDS_CACHE.get(cls);
            if (fields == null) {
                List<Field> found = new ArrayList<>();
                for (Field f : cls.getDeclaredFields()) {
                    if (f.getType() == String.class) {
                        f.setAccessible(true);
                        found.add(f);
                    }
                }
                fields = found.toArray(new Field[0]);
                STRING_FIELDS_CACHE.put(cls, fields);
            }
            for (Field f : fields) {
                Object v = f.get(rawPhotoViewer);
                if (v instanceof String) {
                    String s = (String) v;
                    if (s.startsWith("/") && AiMediaResolver.isSupportedImagePath(s)) {
                        return s;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }
}
