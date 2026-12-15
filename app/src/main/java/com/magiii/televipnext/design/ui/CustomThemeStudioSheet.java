package com.magiii.televipnext.design.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.config.SettingsBackupManager;
import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.atmosphere.AtmospherePacks;
import com.magiii.televipnext.design.atmosphere.ParticleOverlayView;
import com.magiii.televipnext.design.atmosphere.ParticleShape;
import com.magiii.televipnext.design.custom.CustomMediaCache;
import com.magiii.televipnext.design.custom.CustomThemeCodec;
import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.MaterialRenderer;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.design.tokens.PaletteSource;
import com.magiii.televipnext.features.ui.theming.TelegramThemeEngine;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
/**
 * Interactive in-app Custom Theme Studio allowing users to design, preview live, attach custom
 * WebP badge/header artwork (<= 96 KB), and import/export portable {@code .tvtheme.json} themes.
 */
public final class CustomThemeStudioSheet {

    private static final int[] ACCENT_SWATCHES = {
            0xFF007AFF, 0xFFC81E2B, 0xFFD97706, 0xFF0F8A5F,
            0xFFDB2777, 0xFF6D28D9, 0xFF0891B2, 0xFFEA580C
    };

    private static final int[] SECONDARY_SWATCHES = {
            0xFF5856D6, 0xFFD97706, 0xFFEC4899, 0xFF0284C7,
            0xFF9333EA, 0xFF10B981, 0xFFEF4444, 0xFFF59E0B
    };

    private CustomThemeStudioSheet() {}

    public static void show(final Activity activity, final Runnable onDesignApplied) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        try {
            final boolean light = Theme.isLight();
            final UiDesign.Palette[] paletteHolder = {UiDesign.Palette.of(light)};
            final boolean rtl = Translator.isRtl();
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final java.util.concurrent.atomic.AtomicBoolean dismissed = new java.util.concurrent.atomic.AtomicBoolean(false);

            DesignConfig.State initialCfg = DesignConfig.getStateCopy();
            final CustomThemeSpec[] draftHolder = new CustomThemeSpec[1];
            CustomThemeSpec existingActive = initialCfg.getActiveCustomTheme();
            if (existingActive != null) {
                draftHolder[0] = existingActive.copy();
            } else if (!initialCfg.customThemes.isEmpty()) {
                draftHolder[0] = initialCfg.customThemes.get(0).copy();
            } else {
                draftHolder[0] = CustomThemeSpec.createVietnamNonLaStarter();
            }
            draftHolder[0].normalize();

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, paletteHolder[0], mediumTf, Translator.get(Keys.DesignCustomStudioOpen), 0.92f, 700)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            final java.util.function.Consumer<String> showSheetToast = sheet::showToast;
            LinearLayout content = sheet.content;

            // 1. Live Interactive Preview Card
            final FrameLayout previewFrame = new FrameLayout(activity);
            previewFrame.setClipToPadding(false);
            content.addView(previewFrame, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 138)));

            // 2. Saved Themes Library Bar
            final LinearLayout libraryCard = UiSheetComponents.createCard(activity, paletteHolder[0]);
            content.addView(libraryCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Editor Card (Name, Material, Swatches, Corner Roundness, Motif, Particles, Media)
            final LinearLayout editorCard = UiSheetComponents.createCard(activity, paletteHolder[0]);
            content.addView(editorCard, UiSheetComponents.topMarginLp(activity, 12));

            // 4. Import / Export .tvtheme.json & Native Telegram .attheme Card
            final LinearLayout ioCard = UiSheetComponents.createCard(activity, paletteHolder[0]);
            content.addView(ioCard, UiSheetComponents.topMarginLp(activity, 12));

            // 5. Save & Apply Primary CTA container (re-styled on live retheme)
            final FrameLayout saveBtnWrap = new FrameLayout(activity);
            content.addView(saveBtnWrap, UiSheetComponents.topMarginLp(activity, 12));

            final LinearLayout[] previewCardHolder = new LinearLayout[1];
            final Runnable[] rebuildAll = new Runnable[1];
            final Runnable[] rethemeAndRebuild = new Runnable[1];

            final Runnable refreshPreview = () -> renderPreview(
                    activity, previewFrame, draftHolder[0], light, rtl, mediumTf, previewCardHolder);

            final Runnable updatePreviewCornerInPlace = () -> {
                LinearLayout cardView = previewCardHolder[0];
                if (cardView == null) {
                    refreshPreview.run();
                    return;
                }
                float d = activity.getResources().getDisplayMetrics().density;
                ColorTokens t = resolveDraftTokens(draftHolder[0], light);
                cardView.setBackground(MaterialRenderer.createCardDrawable(t, d));
            };

            final Runnable buildIoAndSave = () -> {
                UiDesign.Palette curP = paletteHolder[0];
                ioCard.removeAllViews();
                ioCard.setBackground(UiDesign.createCardDrawable(curP, AndroidHelpers.dp(activity, curP.cardRadiusDp)));

                LinearLayout ioBtns = new LinearLayout(activity);
                ioBtns.setOrientation(LinearLayout.HORIZONTAL);
                ioBtns.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                ioBtns.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));

                TextView importBtn = UiSheetComponents.createActionButton(activity, curP, mediumTf,
                        Translator.get(Keys.DesignCustomImportJson), UiSheetComponents.BUTTON_SECONDARY);
                TextView exportBtn = UiSheetComponents.createActionButton(activity, curP, mediumTf,
                        Translator.get(Keys.DesignCustomExportJson), UiSheetComponents.BUTTON_SECONDARY);
                LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f);
                b1.setMarginEnd(AndroidHelpers.dp(activity, 8));
                ioBtns.addView(importBtn, b1);
                ioBtns.addView(exportBtn, new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 42), 1f));
                ioCard.addView(ioBtns);

                LinearLayout atThemeWrap = new LinearLayout(activity);
                atThemeWrap.setOrientation(LinearLayout.VERTICAL);
                atThemeWrap.setPadding(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));
                TextView exportAtThemeBtn = UiSheetComponents.createActionButton(activity, curP, mediumTf,
                        Translator.get(Keys.DesignCustomExportAtTheme), UiSheetComponents.BUTTON_SECONDARY);
                atThemeWrap.addView(exportAtThemeBtn, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42)));
                ioCard.addView(atThemeWrap);

                exportBtn.setOnClickListener(v -> {
                    CustomThemeSpec spec = draftHolder[0].copy();
                    spec.normalize();
                    String json = CustomThemeCodec.exportToJson(spec, true);
                    AndroidHelpers.copyToClipboard(activity, spec.name, json);
                    String fileName = CustomThemeCodec.buildExportFileName(spec);
                    ModuleStorage.getStorage().post(() -> {
                        String savedPath = SettingsBackupManager.writeJsonToDownloads(activity, fileName, json);
                        String target = savedPath != null ? savedPath : fileName;
                        MainThread.post(() -> {
                            if (dismissed.get() || activity.isFinishing() || activity.isDestroyed()) return;
                            showSheetToast.accept(String.format(Translator.get(Keys.DesignCustomExported), target));
                        });
                    });
                });

                exportAtThemeBtn.setOnClickListener(v -> {
                    CustomThemeSpec spec = draftHolder[0].copy();
                    spec.normalize();
                    ColorTokens tokens = resolveDraftTokens(spec, light);
                    String atTheme = TelegramThemeEngine.buildAtThemeContent(
                            spec.name, tokens, DesignConfig.getStateCopy(), !light);
                    String baseFile = CustomThemeCodec.buildExportFileName(spec);
                    String suffix = light ? "_light.attheme" : "_dark.attheme";
                    String fileName = baseFile.endsWith(CustomThemeCodec.FILE_EXTENSION)
                            ? baseFile.substring(0, baseFile.length() - CustomThemeCodec.FILE_EXTENSION.length()) + suffix
                            : baseFile + suffix;
                    AndroidHelpers.copyToClipboard(activity, spec.name, atTheme);
                    ModuleStorage.getStorage().post(() -> {
                        String savedPath = SettingsBackupManager.writeTextToDownloads(
                                activity, fileName, atTheme, "application/octet-stream");
                        String target = savedPath != null ? savedPath : fileName;
                        MainThread.post(() -> {
                            if (dismissed.get() || activity.isFinishing() || activity.isDestroyed()) return;
                            showSheetToast.accept(String.format(Translator.get(Keys.DesignCustomExportedAtTheme), target));
                        });
                    });
                });

                importBtn.setOnClickListener(v -> {
                    String clip = AndroidHelpers.readClipboardText(activity);
                    if (clip != null && clip.contains(CustomThemeCodec.FORMAT_ID)) {
                        CustomThemeCodec.ParseResult parsed = CustomThemeCodec.parseFromJson(clip);
                        if (parsed.valid && parsed.theme != null) {
                            draftHolder[0] = parsed.theme.copy();
                            DesignConfig.upsertCustomTheme(draftHolder[0], true);
                            rethemeAndRebuild[0].run();
                            if (onDesignApplied != null) onDesignApplied.run();
                            showSheetToast.accept(String.format(
                                    Translator.get(Keys.DesignCustomImportSuccess), draftHolder[0].name));
                            return;
                        }
                        if (parsed.unsupportedVersion) {
                            showSheetToast.accept(Translator.get(Keys.SettingsBackupUnsupportedVersion));
                            return;
                        }
                    }
                    UiFilePicker.openDocument(activity, "*/*", null, uri -> {
                        if (uri == null || dismissed.get()) return;
                        ModuleStorage.getStorage().post(() -> {
                            String raw = readTextFromUri(activity, uri, CustomThemeCodec.MAX_JSON_BYTES);
                            CustomThemeCodec.ParseResult parsed = CustomThemeCodec.parseFromJson(raw);
                            MainThread.post(() -> {
                                if (dismissed.get() || activity.isFinishing() || activity.isDestroyed()) return;
                                if (!parsed.valid || parsed.theme == null) {
                                    showSheetToast.accept(parsed.unsupportedVersion
                                            ? Translator.get(Keys.SettingsBackupUnsupportedVersion)
                                            : Translator.get(Keys.DesignCustomImportInvalid));
                                    return;
                                }
                                draftHolder[0] = parsed.theme.copy();
                                DesignConfig.upsertCustomTheme(draftHolder[0], true);
                                rethemeAndRebuild[0].run();
                                if (onDesignApplied != null) onDesignApplied.run();
                                showSheetToast.accept(String.format(
                                        Translator.get(Keys.DesignCustomImportSuccess), draftHolder[0].name));
                            });
                        });
                    });
                });

                saveBtnWrap.removeAllViews();
                TextView saveBtn = UiSheetComponents.createActionButton(activity, curP, mediumTf,
                        Translator.get(Keys.DesignCustomSaveApply), UiSheetComponents.BUTTON_PRIMARY);
                saveBtn.setOnClickListener(v -> {
                    CustomThemeSpec saved = DesignConfig.upsertCustomTheme(draftHolder[0], true);
                    if (saved != null) {
                        draftHolder[0] = saved.copy();
                    }
                    Toast.makeText(activity, Translator.get(Keys.DesignCustomSavedToast), Toast.LENGTH_SHORT).show();
                    sheet.dismiss();
                    if (onDesignApplied != null) onDesignApplied.run();
                });
                saveBtnWrap.addView(saveBtn, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            };

            rebuildAll[0] = () -> {
                UiDesign.Palette curP = paletteHolder[0];
                libraryCard.setBackground(UiDesign.createCardDrawable(curP, AndroidHelpers.dp(activity, curP.cardRadiusDp)));
                editorCard.setBackground(UiDesign.createCardDrawable(curP, AndroidHelpers.dp(activity, curP.cardRadiusDp)));
                refreshPreview.run();
                rebuildLibraryCard(activity, libraryCard, curP, mediumTf, rtl, draftHolder,
                        rebuildAll[0], rethemeAndRebuild[0], onDesignApplied);
                rebuildEditorCard(activity, editorCard, curP, light, mediumTf, rtl,
                        draftHolder, updatePreviewCornerInPlace, rebuildAll[0], showSheetToast);
                buildIoAndSave.run();
            };

            rethemeAndRebuild[0] = () -> {
                UiDesign.Palette fresh = UiDesign.Palette.of(Theme.isLight());
                paletteHolder[0] = fresh;
                sheet.retheme(fresh);
                rebuildAll[0].run();
            };

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                UiFilePicker.clearPendingCallback();
            });
            rebuildAll[0].run();
            sheet.present(light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static ColorTokens resolveDraftTokens(CustomThemeSpec spec, boolean light) {
        DesignConfig.State previewCfg = new DesignConfig.State();
        previewCfg.paletteSource = PaletteSource.CUSTOM.id;
        previewCfg.material = spec.material;
        previewCfg.cornerScale = spec.cornerScale;
        previewCfg.activeCustomThemeId = spec.id;
        previewCfg.customThemes.add(spec.copy());
        previewCfg.particleIntensity = 80;

        SurfaceMaterial mat = spec.resolveMaterial();
        MaterialSpec mSpec = MaterialSpec.of(mat, spec.cornerScale);
        AtmospherePack pack = AtmosphereEngine.resolveActivePack(previewCfg, 2026, 7, 15);
        int acc = ContrastGuard.parseHexColor(light ? spec.accentLight : spec.accentDark, 0xFF007AFF);
        int sec = ContrastGuard.parseHexColor(light ? spec.secondaryLight : spec.secondaryDark, 0xFF5856D6);
        int tint = ContrastGuard.parseHexColor(light ? spec.surfaceTintLight : spec.surfaceTintDark, light ? 0xFFF2F6FC : 0xFF0A101C);
        return PaletteEngine.synthesizeTokens(mat, PaletteSource.CUSTOM, mSpec, pack, light, acc, sec, tint);
    }

    private static void renderPreview(
            Context ctx,
            FrameLayout host,
            CustomThemeSpec spec,
            boolean light,
            boolean rtl,
            Typeface mediumTf,
            LinearLayout[] previewCardHolder) {
        host.removeAllViews();
        float d = ctx.getResources().getDisplayMetrics().density;

        DesignConfig.State previewCfg = new DesignConfig.State();
        previewCfg.paletteSource = PaletteSource.CUSTOM.id;
        previewCfg.material = spec.material;
        previewCfg.cornerScale = spec.cornerScale;
        previewCfg.activeCustomThemeId = spec.id;
        previewCfg.customThemes.add(spec.copy());
        previewCfg.particleIntensity = 80;

        SurfaceMaterial mat = spec.resolveMaterial();
        AtmospherePack pack = AtmosphereEngine.resolveActivePack(previewCfg, 2026, 7, 15);
        ColorTokens t = resolveDraftTokens(spec, light);

        // Backdrop
        FrameLayout canvasBox = new FrameLayout(ctx);
        canvasBox.setBackground(MaterialRenderer.createBackdropDrawable(t));
        canvasBox.setClipToOutline(true);
        canvasBox.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), AndroidHelpers.dp(ctx, 18));
            }
        });

        // Header motif or custom banner
        AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(ctx);
        headerDecor.configure(pack, light);
        canvasBox.addView(headerDecor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(ctx, 32), Gravity.TOP));

        // Particle overlay
        ParticleOverlayView particles = new ParticleOverlayView(ctx);
        particles.configure(pack, light, Math.min(0.8f, pack.particleDensity));
        canvasBox.addView(particles, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Mock card inside preview
        LinearLayout mockCard = new LinearLayout(ctx);
        mockCard.setOrientation(LinearLayout.HORIZONTAL);
        mockCard.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        mockCard.setGravity(Gravity.CENTER_VERTICAL);
        mockCard.setPadding(AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 12));
        mockCard.setBackground(MaterialRenderer.createCardDrawable(t, d));

        ImageView emblem = new ImageView(ctx);
        final String badgeKey = spec.hasBadgeImage() ? spec.badgeImageWebpBase64 : "";
        Bitmap customBadge = !badgeKey.isEmpty() ? CustomMediaCache.getCached(badgeKey) : null;
        if (customBadge != null) {
            emblem.setImageBitmap(customBadge);
            emblem.setScaleType(ImageView.ScaleType.CENTER_CROP);
        } else {
            emblem.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(pack, t.accentBlue));
            if (!badgeKey.isEmpty()) {
                emblem.setTag(badgeKey);
                CustomMediaCache.decodeAsync(badgeKey, decoded -> {
                    if (badgeKey.equals(emblem.getTag()) && decoded != null && !decoded.isRecycled()) {
                        emblem.setImageBitmap(decoded);
                        emblem.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    }
                });
            }
        }
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 34), AndroidHelpers.dp(ctx, 34));
        eLp.setMarginEnd(AndroidHelpers.dp(ctx, 12));
        mockCard.addView(emblem, eLp);

        LinearLayout txtCol = new LinearLayout(ctx);
        txtCol.setOrientation(LinearLayout.VERTICAL);
        TextView nameTv = new TextView(ctx);
        nameTv.setText(spec.name);
        nameTv.setTextColor(t.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        nameTv.setTypeface(mediumTf);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        txtCol.addView(nameTv);

        double ratio = ContrastGuard.contrastRatio(t.accentText, ContrastGuard.compositeOver(t.cardFillTop, t.baseBg));
        TextView metaTv = new TextView(ctx);
        metaTv.setText(Translator.get(mat.labelKey) + " \u00B7 "
                + Translator.get(Keys.DesignCustomContrastOk,
                String.format(Locale.US, "%.1f", ratio)));
        metaTv.setTextColor(t.accentText);
        metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        metaTv.setSingleLine(true);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        metaTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        metaTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        txtCol.addView(metaTv);

        LinearLayout.LayoutParams txtLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        txtLp.setMarginEnd(AndroidHelpers.dp(ctx, 8));
        mockCard.addView(txtCol, txtLp);

        // Sample accent pill
        View accentDot = new View(ctx);
        accentDot.setBackground(MaterialRenderer.createPrimaryButtonDrawable(t, AndroidHelpers.dp(ctx, 12), d));
        mockCard.addView(accentDot, new LinearLayout.LayoutParams(AndroidHelpers.dp(ctx, 42), AndroidHelpers.dp(ctx, 24)));

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        cardLp.setMargins(AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 32), AndroidHelpers.dp(ctx, 14), AndroidHelpers.dp(ctx, 14));
        canvasBox.addView(mockCard, cardLp);
        previewCardHolder[0] = mockCard;

        host.addView(canvasBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private static void rebuildLibraryCard(
            Activity activity,
            LinearLayout card,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            CustomThemeSpec[] draftHolder,
            Runnable rebuildAll,
            Runnable rethemeAndRebuild,
            Runnable onDesignApplied) {
        card.removeAllViews();
        DesignConfig.State st = DesignConfig.getState();

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(Keys.DesignCustomSavedThemes));
        titleTv.setTextColor(p.tokens.accentText);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView newBtn = createChip(activity, p, mediumTf, "+ " + Translator.get(Keys.DesignCustomNewFromPreset), true);
        newBtn.setOnClickListener(v -> {
            CustomThemeSpec fresh = CustomThemeSpec.createVietnamNonLaStarter();
            fresh.id = "";
            fresh.name = Translator.get(Keys.DesignCustomThemeDefaultName, st.customThemes.size() + 1);
            fresh.normalize();
            draftHolder[0] = fresh;
            rebuildAll.run();
        });
        header.addView(newBtn);
        card.addView(header);

        HorizontalScrollView hsv = new HorizontalScrollView(activity);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setFillViewport(true);
        LinearLayout strip = new LinearLayout(activity);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        strip.setPadding(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 12));

        List<CustomThemeSpec> themes = st.customThemes;
        if (themes.isEmpty()) {
            TextView chip = createChip(activity, p, mediumTf, draftHolder[0].name, true);
            strip.addView(chip);
        } else {
            for (CustomThemeSpec item : themes) {
                boolean selected = item.id.equals(draftHolder[0].id);
                TextView chip = createChip(activity, p, mediumTf, item.name, selected);
                chip.setOnClickListener(v -> {
                    draftHolder[0] = item.copy();
                    rebuildAll.run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMarginEnd(AndroidHelpers.dp(activity, 8));
                strip.addView(chip, lp);
            }
            if (st.findCustomTheme(draftHolder[0].id) != null) {
                TextView delChip = createChip(activity, p, mediumTf, Translator.get(Keys.DesignCustomDeleteTheme), false);
                delChip.setTextColor(p.tokens.dangerRed);
                delChip.setOnClickListener(v -> {
                    final String deleteId = draftHolder[0].id;
                    final String deleteName = draftHolder[0].name;
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.DesignCustomDeleteTheme))
                            .setMessage(deleteName)
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .setPositiveButton(Translator.get(Keys.DesignCustomDeleteTheme), () -> {
                                DesignConfig.deleteCustomTheme(deleteId);
                                DesignConfig.State next = DesignConfig.getState();
                                draftHolder[0] = !next.customThemes.isEmpty()
                                        ? next.customThemes.get(0).copy()
                                        : CustomThemeSpec.createVietnamNonLaStarter();
                                rethemeAndRebuild.run();
                                if (onDesignApplied != null) onDesignApplied.run();
                            })
                            .show();
                });
                strip.addView(delChip);
            }
        }
        hsv.addView(strip);
        card.addView(hsv);
    }

    private static void rebuildEditorCard(
            Activity activity,
            LinearLayout card,
            UiDesign.Palette p,
            boolean light,
            Typeface mediumTf,
            boolean rtl,
            CustomThemeSpec[] draftHolder,
            Runnable refreshPreview,
            Runnable rebuildAll,
            java.util.function.Consumer<String> showSheetToast) {
        card.removeAllViews();
        CustomThemeSpec spec = draftHolder[0];

        // A. Name row (tap to rename via UiDialog)
        LinearLayout nameRow = createSettingRow(activity, p, rtl,
                Translator.get(Keys.DesignCustomThemeName), spec.name, () ->
                        showTextInputDialog(activity, Translator.get(Keys.DesignCustomThemeName),
                                Translator.get(Keys.DesignCustomThemeName), spec.name, input -> {
                                    if (input != null && !input.trim().isEmpty()) {
                                        spec.name = input.trim();
                                        spec.normalize();
                                        rebuildAll.run();
                                    }
                                }));
        card.addView(nameRow);

        // B. Base Material 2x2 Grid (zero truncation even for "Neon Aurora" & verbose locales)
        card.addView(UiSheetComponents.createDivider(activity, p));
        card.addView(createMiniLabel(activity, p, rtl, Translator.get(Keys.DesignSurfaceMaterial)));
        LinearLayout matGrid = new LinearLayout(activity);
        matGrid.setOrientation(LinearLayout.VERTICAL);
        matGrid.setPadding(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        SurfaceMaterial[] materials = SurfaceMaterial.values();
        SurfaceMaterial curMat = spec.resolveMaterial();
        float chipRadius = AndroidHelpers.dp(activity, p.usesFloatingChrome ? 11f : 9f);
        for (int rowIdx = 0; rowIdx < materials.length; rowIdx += 2) {
            LinearLayout matRow = new LinearLayout(activity);
            matRow.setOrientation(LinearLayout.HORIZONTAL);
            matRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
            if (rowIdx > 0) rLp.topMargin = AndroidHelpers.dp(activity, 8);
            for (int col = 0; col < 2; col++) {
                int idx = rowIdx + col;
                if (idx >= materials.length) break;
                final SurfaceMaterial m = materials[idx];
                TextView chip = createSolidSelectableChip(
                        activity, p, mediumTf, Translator.get(m.labelKey), m == curMat, chipRadius);
                chip.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    spec.material = m.slug;
                    rebuildAll.run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) lp.setMarginEnd(AndroidHelpers.dp(activity, 4));
                else lp.setMarginStart(AndroidHelpers.dp(activity, 4));
                matRow.addView(chip, lp);
            }
            matGrid.addView(matRow, rLp);
        }
        card.addView(matGrid);

        // C. Accent & Secondary Color Swatches + Custom Hex tap (mode-aware Light vs Dark)
        card.addView(UiSheetComponents.createDivider(activity, p));
        String activeAccentHex = light ? spec.accentLight : spec.accentDark;
        card.addView(buildColorSwatchSection(activity, p, mediumTf, rtl,
                Translator.get(Keys.DesignCustomAccentColor),
                activeAccentHex, ACCENT_SWATCHES, hex -> {
                    if (light) {
                        spec.accentLight = hex;
                        spec.accentDark = ContrastGuard.toRgbHex(
                                ContrastGuard.blend(ContrastGuard.parseHexColor(hex, 0xFF58A6FF), 0xFFFFFFFF, 0.25f));
                        spec.particleColorLight = hex;
                        spec.particleColorDark = spec.accentDark;
                    } else {
                        spec.accentDark = hex;
                        spec.particleColorDark = hex;
                    }
                    rebuildAll.run();
                }));

        String activeSecondaryHex = light ? spec.secondaryLight : spec.secondaryDark;
        card.addView(buildColorSwatchSection(activity, p, mediumTf, rtl,
                Translator.get(Keys.DesignCustomSecondaryColor),
                activeSecondaryHex, SECONDARY_SWATCHES, hex -> {
                    if (light) {
                        spec.secondaryLight = hex;
                        spec.secondaryDark = ContrastGuard.toRgbHex(
                                ContrastGuard.blend(ContrastGuard.parseHexColor(hex, 0xFFA78BFA), 0xFFFFFFFF, 0.25f));
                    } else {
                        spec.secondaryDark = hex;
                    }
                    rebuildAll.run();
                }));

        // D. Corner Roundness Slider (70% .. 135%)
        card.addView(UiSheetComponents.createDivider(activity, p));
        int cornerPct = Math.round(spec.cornerScale * 100f);
        LinearLayout cornerBox = new LinearLayout(activity);
        cornerBox.setOrientation(LinearLayout.VERTICAL);
        cornerBox.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 6));
        LinearLayout cornerTop = new LinearLayout(activity);
        cornerTop.setOrientation(LinearLayout.HORIZONTAL);
        cornerTop.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        TextView cLbl = new TextView(activity);
        cLbl.setText(Translator.get(Keys.DesignCustomCornerScale));
        cLbl.setTextColor(p.textPrimary);
        cLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        cLbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        cLbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        final TextView cVal = new TextView(activity);
        cVal.setText(cornerPct + "%");
        cVal.setTextColor(p.tokens.accentText);
        cVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        cVal.setTypeface(mediumTf);
        cornerTop.addView(cLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cornerTop.addView(cVal);
        cornerBox.addView(cornerTop);
        UiDesign.UiSliderView cornerSlider = new UiDesign.UiSliderView(activity, p, 70, 135, 5, cornerPct, rtl);
        cornerSlider.setOnValueChangeListener((v, fromUser, finished) -> {
            cVal.setText(v + "%");
            spec.cornerScale = v / 100f;
            if (finished) {
                rebuildAll.run();
            } else {
                refreshPreview.run();
            }
        });
        cornerBox.addView(cornerSlider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidHelpers.dp(activity, 42)));
        card.addView(cornerBox);

        // E. Base Header & Emblem Motif selector
        card.addView(UiSheetComponents.createDivider(activity, p));
        card.addView(createMiniLabel(activity, p, rtl, Translator.get(Keys.DesignCustomBaseAtmosphere)));
        HorizontalScrollView motifScroll = new HorizontalScrollView(activity);
        motifScroll.setHorizontalScrollBarEnabled(false);
        motifScroll.setFillViewport(true);
        LinearLayout motifStrip = new LinearLayout(activity);
        motifStrip.setOrientation(LinearLayout.HORIZONTAL);
        motifStrip.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        motifStrip.setPadding(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        List<AtmospherePack> motifChoices = new ArrayList<>();
        motifChoices.add(AtmospherePacks.NONE);
        motifChoices.addAll(AtmospherePacks.allBuiltIn());
        for (AtmospherePack pk : motifChoices) {
            boolean sel = pk.id.equals(spec.baseAtmosphereId);
            TextView chip = createChip(activity, p, mediumTf, Translator.get(pk.titleKey), sel);
            chip.setOnClickListener(v -> {
                spec.baseAtmosphereId = pk.id;
                rebuildAll.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(AndroidHelpers.dp(activity, 6));
            motifStrip.addView(chip, lp);
        }
        motifScroll.addView(motifStrip);
        card.addView(motifScroll);

        // F. Particle Shape selector
        card.addView(UiSheetComponents.createDivider(activity, p));
        card.addView(createMiniLabel(activity, p, rtl, Translator.get(Keys.DesignParticleShape)));
        HorizontalScrollView partScroll = new HorizontalScrollView(activity);
        partScroll.setHorizontalScrollBarEnabled(false);
        partScroll.setFillViewport(true);
        LinearLayout partStrip = new LinearLayout(activity);
        partStrip.setOrientation(LinearLayout.HORIZONTAL);
        partStrip.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        partStrip.setPadding(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 10));
        ParticleShape curShape = spec.resolveParticleShape();
        for (ParticleShape sh : ParticleShape.values()) {
            TextView chip = createChip(activity, p, mediumTf, Translator.get(sh.labelKey), sh == curShape);
            chip.setOnClickListener(v -> {
                spec.particleShape = sh.id;
                rebuildAll.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(AndroidHelpers.dp(activity, 6));
            partStrip.addView(chip, lp);
        }
        partScroll.addView(partStrip);
        card.addView(partScroll);

        // G. Attach Custom Badge & Header Banner Images (compressed via native Android 12+ WEBP_LOSSY <= 96 KB)
        card.addView(UiSheetComponents.createDivider(activity, p));
        card.addView(createImageAttachRow(activity, p, rtl,
                Translator.get(Keys.DesignCustomAttachBadge),
                spec.hasBadgeImage(),
                () -> pickAndCompressImage(activity,
                        CustomThemeCodec.MAX_BADGE_DIM_PX, CustomThemeCodec.MAX_BADGE_DIM_PX,
                        b64 -> {
                            spec.badgeImageWebpBase64 = b64;
                            rebuildAll.run();
                        },
                        showSheetToast),
                () -> {
                    spec.badgeImageWebpBase64 = "";
                    rebuildAll.run();
                }));

        card.addView(UiSheetComponents.createDivider(activity, p));
        card.addView(createImageAttachRow(activity, p, rtl,
                Translator.get(Keys.DesignCustomAttachBanner),
                spec.hasHeaderBanner(),
                () -> pickAndCompressImage(activity,
                        CustomThemeCodec.MAX_BANNER_WIDTH_PX, CustomThemeCodec.MAX_BANNER_HEIGHT_PX,
                        b64 -> {
                            spec.headerBannerWebpBase64 = b64;
                            rebuildAll.run();
                        },
                        showSheetToast),
                () -> {
                    spec.headerBannerWebpBase64 = "";
                    rebuildAll.run();
                }));
    }

    private static LinearLayout buildColorSwatchSection(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl,
            String label, String currentHex, int[] swatches, java.util.function.Consumer<String> onPick) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 6));

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl = new TextView(activity);
        lbl.setText(label);
        lbl.setTextColor(p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        TextView hexBtn = createChip(activity, p, mediumTf, currentHex, false);
        hexBtn.setOnClickListener(v -> showTextInputDialog(activity, label, "#RRGGBB", currentHex, raw -> {
            if (raw != null && !raw.trim().isEmpty()) {
                int c = ContrastGuard.parseHexColor(raw.trim(), ContrastGuard.parseHexColor(currentHex, 0xFF007AFF));
                onPick.accept(ContrastGuard.toRgbHex(c));
            }
        }));
        top.addView(lbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(hexBtn);
        box.addView(top);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setPadding(0, AndroidHelpers.dp(activity, 6), 0, AndroidHelpers.dp(activity, 4));
        int currentColor = ContrastGuard.parseHexColor(currentHex, 0xFF007AFF);
        for (int swatch : swatches) {
            boolean sel = (swatch & 0x00FFFFFF) == (currentColor & 0x00FFFFFF);
            FrameLayout cell = new FrameLayout(activity);
            cell.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 20)));
            View dot = new View(activity);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(swatch);
            if (sel) {
                bg.setStroke(AndroidHelpers.dp(activity, 2.5f), p.textPrimary);
            }
            dot.setBackground(bg);
            FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(AndroidHelpers.dp(activity, 28), AndroidHelpers.dp(activity, 28), Gravity.CENTER);
            cell.addView(dot, dLp);
            cell.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                onPick.accept(ContrastGuard.toRgbHex(swatch));
            });
            row.addView(cell, new LinearLayout.LayoutParams(0, AndroidHelpers.dp(activity, 40), 1f));
        }
        box.addView(row);
        return box;
    }

    private static LinearLayout createImageAttachRow(
            Activity activity, UiDesign.Palette p, boolean rtl,
            String title, boolean hasImage, Runnable onPick, Runnable onClear) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(activity, 50));
        row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onPick.run());

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(tTv);
        if (hasImage) {
            TextView sub = new TextView(activity);
            sub.setText(Translator.get(Keys.DesignCustomImageAttached));
            sub.setTextColor(p.tokens.accentText);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(sub);
        }
        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (hasImage) {
            TextView clearBtn = new TextView(activity);
            clearBtn.setText(Translator.get(Keys.DesignCustomClearImage));
            clearBtn.setTextColor(p.tokens.dangerRed);
            clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            clearBtn.setGravity(Gravity.CENTER);
            clearBtn.setMinimumHeight(AndroidHelpers.dp(activity, 40));
            clearBtn.setPadding(AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 12), AndroidHelpers.dp(activity, 8));
            clearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 10)));
            clearBtn.setOnClickListener(v -> onClear.run());
            row.addView(clearBtn);
        }
        return row;
    }

    private static void pickAndCompressImage(
            Activity activity, int maxW, int maxH,
            java.util.function.Consumer<String> onEncoded,
            java.util.function.Consumer<String> showSheetToast) {
        UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            ModuleStorage.getStorage().post(() -> {
                String encoded = "";
                try {
                    BitmapFactory.Options bounds = new BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    try (InputStream boundsIn = activity.getContentResolver().openInputStream(uri)) {
                        if (boundsIn != null) {
                            BitmapFactory.decodeStream(boundsIn, null, bounds);
                        }
                    }
                    int sampleSize = 1;
                    int targetW = Math.max(1, maxW * 2);
                    int targetH = Math.max(1, maxH * 2);
                    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                        int halfW = bounds.outWidth / 2;
                        int halfH = bounds.outHeight / 2;
                        while ((halfW / sampleSize) >= targetW && (halfH / sampleSize) >= targetH) {
                            sampleSize *= 2;
                        }
                    }
                    BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
                    decodeOpts.inSampleSize = sampleSize;
                    try (InputStream decodeIn = activity.getContentResolver().openInputStream(uri)) {
                        if (decodeIn != null) {
                            Bitmap bmp = BitmapFactory.decodeStream(decodeIn, null, decodeOpts);
                            if (bmp != null) {
                                try {
                                    encoded = CustomThemeCodec.encodeBitmapToWebpBase64(bmp, maxW, maxH);
                                } finally {
                                    if (!bmp.isRecycled()) bmp.recycle();
                                }
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
                final String result = encoded;
                MainThread.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (result.isEmpty()) {
                        showSheetToast.accept(Translator.get(Keys.DesignCustomImageFailed));
                    } else {
                        onEncoded.accept(result);
                    }
                });
            });
        });
    }

    private static LinearLayout createSettingRow(
            Context ctx, UiDesign.Palette p, boolean rtl, String title, String value, Runnable onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(AndroidHelpers.dp(ctx, 50));
        row.setPadding(AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onClick.run());

        TextView tTv = new TextView(ctx);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        TextView vTv = new TextView(ctx);
        vTv.setText(value);
        vTv.setTextColor(p.tokens.accentText);
        vTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        vTv.setSingleLine(true);
        vTv.setEllipsize(TextUtils.TruncateAt.END);
        vTv.setMaxWidth(AndroidHelpers.dp(ctx, 180));

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tLp.setMarginEnd(AndroidHelpers.dp(ctx, 10));
        row.addView(tTv, tLp);
        row.addView(vTv);
        return row;
    }

    private static TextView createMiniLabel(Context ctx, UiDesign.Palette p, boolean rtl, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        tv.setPadding(AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 16), AndroidHelpers.dp(ctx, 6));
        return tv;
    }

    private static TextView createSolidSelectableChip(
            Context ctx, UiDesign.Palette p, Typeface tf, String text, boolean selected, float radius) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        tv.setTypeface(tf);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMinimumHeight(AndroidHelpers.dp(ctx, 40));
        tv.setPadding(AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 10), AndroidHelpers.dp(ctx, 8));
        DesignStudioWidgets.styleSelectableChip(ctx, p, tv, selected, radius);
        UiDesign.attachPressScale(tv);
        return tv;
    }

    private static TextView createChip(Context ctx, UiDesign.Palette p, Typeface tf, String text, boolean selected) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(selected ? p.tokens.accentText : p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(selected ? tf : Typeface.DEFAULT);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setMinimumHeight(AndroidHelpers.dp(ctx, 40));
        tv.setPadding(AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 8), AndroidHelpers.dp(ctx, 12), AndroidHelpers.dp(ctx, 8));
        float r = AndroidHelpers.dp(ctx, 10);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, AndroidHelpers.dp(ctx, 0.8f)), selected ? p.accentBlue : p.divider);
        tv.setBackground(bg);
        tv.setForeground(UiDesign.createPillRippleOverlay(p.ripple, r));
        UiDesign.attachPressScale(tv);
        return tv;
    }

    private static String readTextFromUri(Context ctx, Uri uri, int maxBytes) {
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            if (is == null) return null;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = is.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) return null;
                baos.write(buf, 0, n);
            }
            return baos.toString(StandardCharsets.UTF_8.name());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void showTextInputDialog(
            Activity activity, String title, String hint, String initialValue,
            java.util.function.Consumer<String> onConfirm) {
        EditText et = UiDialog.createEditText(activity, hint, android.text.InputType.TYPE_CLASS_TEXT);
        if (initialValue != null) {
            et.setText(initialValue);
            et.setSelection(initialValue.length());
        }
        new UiDialog.Builder(activity)
                .setTitle(title)
                .setView(et)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    if (onConfirm != null) {
                        onConfirm.accept(et.getText() != null ? et.getText().toString() : "");
                    }
                })
                .show();
    }

}
