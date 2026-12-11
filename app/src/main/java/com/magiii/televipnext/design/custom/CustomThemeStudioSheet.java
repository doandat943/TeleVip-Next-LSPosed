package com.magiii.televipnext.design.custom;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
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
import com.magiii.televipnext.design.material.MaterialRenderer;
import com.magiii.televipnext.design.material.MaterialSpec;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.design.tokens.PaletteSource;
import com.magiii.televipnext.features.ui.TelegramThemeEngine;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.settings.ui.CreditsSheet;
import com.magiii.televipnext.settings.ui.UiBottomSheet;
import com.magiii.televipnext.settings.ui.UiDesign;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.settings.ui.UiFilePicker;
import com.magiii.televipnext.settings.ui.UiSheetComponents;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
        if (activity == null || activity.isFinishing()) return;
        try {
            final boolean light = Theme.isLight();
            final UiDesign.Palette p = UiDesign.Palette.of(light);
            final boolean rtl = Translator.isRtl();
            final Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            final Handler mainHandler = new Handler(Looper.getMainLooper());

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
                    activity, p, mediumTf, Translator.get(Keys.DesignCustomStudioOpen), 0.92f, 700)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            // 1. Live Interactive Preview Card
            final FrameLayout previewFrame = new FrameLayout(activity);
            previewFrame.setClipToPadding(false);
            content.addView(previewFrame, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 138)));

            // 2. Saved Themes Library Bar
            final LinearLayout libraryCard = UiSheetComponents.createCard(activity, p);
            content.addView(libraryCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. Editor Card (Name, Material, Swatches, Corner Roundness, Motif, Particles, Media)
            final LinearLayout editorCard = UiSheetComponents.createCard(activity, p);
            content.addView(editorCard, UiSheetComponents.topMarginLp(activity, 12));

            // 4. Import / Export .tvtheme.json & Native Telegram .attheme Card
            LinearLayout ioCard = UiSheetComponents.createCard(activity, p);
            LinearLayout ioBtns = new LinearLayout(activity);
            ioBtns.setOrientation(LinearLayout.HORIZONTAL);
            ioBtns.setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 10));

            TextView importBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.DesignCustomImportJson), UiSheetComponents.BUTTON_SECONDARY);
            TextView exportBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.DesignCustomExportJson), UiSheetComponents.BUTTON_SECONDARY);
            LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, dp(activity, 42), 1f);
            b1.setMarginEnd(dp(activity, 8));
            ioBtns.addView(importBtn, b1);
            ioBtns.addView(exportBtn, new LinearLayout.LayoutParams(0, dp(activity, 42), 1f));
            ioCard.addView(ioBtns);

            LinearLayout atThemeWrap = new LinearLayout(activity);
            atThemeWrap.setOrientation(LinearLayout.VERTICAL);
            atThemeWrap.setPadding(dp(activity, 14), 0, dp(activity, 14), dp(activity, 12));
            TextView exportAtThemeBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.DesignCustomExportAtTheme), UiSheetComponents.BUTTON_SECONDARY);
            atThemeWrap.addView(exportAtThemeBtn, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 42)));
            ioCard.addView(atThemeWrap);
            content.addView(ioCard, UiSheetComponents.topMarginLp(activity, 12));

            // 5. Save & Apply Primary CTA
            TextView saveBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.DesignCustomSaveApply), UiSheetComponents.BUTTON_PRIMARY);
            content.addView(saveBtn, UiSheetComponents.topMarginLp(activity, 12));

            final Runnable[] rebuildAll = new Runnable[1];

            final Runnable refreshPreview = () -> renderPreview(activity, previewFrame, draftHolder[0], light, mediumTf);

            rebuildAll[0] = () -> {
                refreshPreview.run();
                rebuildLibraryCard(activity, libraryCard, p, mediumTf, rtl, draftHolder, rebuildAll[0], onDesignApplied);
                rebuildEditorCard(activity, editorCard, p, mediumTf, rtl, mainHandler, draftHolder, refreshPreview, rebuildAll[0]);
            };

            exportBtn.setOnClickListener(v -> {
                CustomThemeSpec spec = draftHolder[0].copy();
                spec.normalize();
                String json = CustomThemeCodec.exportToJson(spec, true);
                copyToClipboard(activity, spec.name, json);
                String fileName = CustomThemeCodec.buildExportFileName(spec);
                String savedPath = SettingsBackupManager.writeJsonToDownloads(activity, fileName, json);
                String target = savedPath != null ? savedPath : fileName;
                Toast.makeText(activity,
                        String.format(Translator.get(Keys.DesignCustomExported), target),
                        Toast.LENGTH_LONG).show();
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
                String savedPath = SettingsBackupManager.writeTextToDownloads(
                        activity, fileName, atTheme, "application/octet-stream");
                copyToClipboard(activity, spec.name, atTheme);
                String target = savedPath != null ? savedPath : fileName;
                Toast.makeText(activity,
                        String.format(Translator.get(Keys.DesignCustomExportedAtTheme), target),
                        Toast.LENGTH_LONG).show();
            });

            importBtn.setOnClickListener(v -> {
                // First try clipboard if it already holds a valid .tvtheme.json, otherwise open document picker
                String clip = readClipboardText(activity);
                if (clip != null && clip.contains(CustomThemeCodec.FORMAT_ID)) {
                    CustomThemeCodec.ParseResult parsed = CustomThemeCodec.parseFromJson(clip);
                    if (parsed.valid && parsed.theme != null) {
                        draftHolder[0] = parsed.theme.copy();
                        DesignConfig.upsertCustomTheme(draftHolder[0], true);
                        rebuildAll[0].run();
                        if (onDesignApplied != null) onDesignApplied.run();
                        Toast.makeText(activity,
                                String.format(Translator.get(Keys.DesignCustomImportSuccess), draftHolder[0].name),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                UiFilePicker.openDocument(activity, "*/*", null, uri -> {
                    if (uri == null) return;
                    MessageStorage.getStorage().post(() -> {
                        String raw = readTextFromUri(activity, uri, CustomThemeCodec.MAX_JSON_BYTES);
                        CustomThemeCodec.ParseResult parsed = CustomThemeCodec.parseFromJson(raw);
                        mainHandler.post(() -> {
                            if (activity.isFinishing()) return;
                            if (!parsed.valid || parsed.theme == null) {
                                Toast.makeText(activity, Translator.get(Keys.DesignCustomImportInvalid), Toast.LENGTH_LONG).show();
                                return;
                            }
                            draftHolder[0] = parsed.theme.copy();
                            DesignConfig.upsertCustomTheme(draftHolder[0], true);
                            rebuildAll[0].run();
                            if (onDesignApplied != null) onDesignApplied.run();
                            Toast.makeText(activity,
                                    String.format(Translator.get(Keys.DesignCustomImportSuccess), draftHolder[0].name),
                                    Toast.LENGTH_SHORT).show();
                        });
                    });
                });
            });

            saveBtn.setOnClickListener(v -> {
                CustomThemeSpec saved = DesignConfig.upsertCustomTheme(draftHolder[0], true);
                if (saved != null) {
                    draftHolder[0] = saved.copy();
                }
                Toast.makeText(activity, Translator.get(Keys.DesignCustomSavedToast), Toast.LENGTH_SHORT).show();
                sheet.dismiss();
                if (onDesignApplied != null) onDesignApplied.run();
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
            Context ctx, FrameLayout host, CustomThemeSpec spec, boolean light, Typeface mediumTf) {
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
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(ctx, 18));
            }
        });

        // Header motif or custom banner
        AtmosphereArtwork.HeaderDecorView headerDecor = new AtmosphereArtwork.HeaderDecorView(ctx);
        headerDecor.configure(pack, light);
        canvasBox.addView(headerDecor, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 32), Gravity.TOP));

        // Particle overlay
        ParticleOverlayView particles = new ParticleOverlayView(ctx);
        particles.configure(pack, light, Math.min(0.8f, pack.particleDensity));
        canvasBox.addView(particles, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Mock card inside preview
        LinearLayout mockCard = new LinearLayout(ctx);
        mockCard.setOrientation(LinearLayout.HORIZONTAL);
        mockCard.setGravity(Gravity.CENTER_VERTICAL);
        mockCard.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12));
        mockCard.setBackground(MaterialRenderer.createCardDrawable(t, d));

        ImageView emblem = new ImageView(ctx);
        Bitmap customBadge = spec.hasBadgeImage() ? CustomThemeCodec.decodeBase64Bitmap(spec.badgeImageWebpBase64) : null;
        if (customBadge != null) {
            emblem.setImageBitmap(customBadge);
            emblem.setScaleType(ImageView.ScaleType.CENTER_CROP);
        } else {
            emblem.setImageDrawable(AtmosphereArtwork.createPackIconDrawable(pack, t.accentBlue));
        }
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(dp(ctx, 34), dp(ctx, 34));
        eLp.rightMargin = dp(ctx, 12);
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
        txtCol.addView(nameTv);

        double ratio = ContrastGuard.contrastRatio(t.accentText, ContrastGuard.compositeOver(t.cardFillTop, t.baseBg));
        TextView metaTv = new TextView(ctx);
        metaTv.setText(Translator.get(mat.labelKey) + " · "
                + String.format(Locale.US, Translator.get(Keys.DesignCustomContrastOk),
                String.format(Locale.US, "%.1f", ratio)));
        metaTv.setTextColor(t.accentText);
        metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        metaTv.setSingleLine(true);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        txtCol.addView(metaTv);

        mockCard.addView(txtCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Sample accent pill
        View accentDot = new View(ctx);
        accentDot.setBackground(MaterialRenderer.createPrimaryButtonDrawable(t, dp(ctx, 12), d));
        mockCard.addView(accentDot, new LinearLayout.LayoutParams(dp(ctx, 42), dp(ctx, 24)));

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        cardLp.setMargins(dp(ctx, 14), dp(ctx, 32), dp(ctx, 14), dp(ctx, 14));
        canvasBox.addView(mockCard, cardLp);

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
            Runnable onDesignApplied) {
        card.removeAllViews();
        DesignConfig.State st = DesignConfig.getState();

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 12), dp(activity, 8));

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(Keys.DesignCustomSavedThemes));
        titleTv.setTextColor(p.accentBlue);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        titleTv.setTypeface(mediumTf);
        header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView newBtn = createChip(activity, p, mediumTf, "+ " + Translator.get(Keys.DesignCustomNewFromPreset), true);
        newBtn.setOnClickListener(v -> {
            CustomThemeSpec fresh = CustomThemeSpec.createVietnamNonLaStarter();
            fresh.id = "";
            fresh.name = "Custom Theme " + (st.customThemes.size() + 1);
            fresh.normalize();
            draftHolder[0] = fresh;
            rebuildAll.run();
        });
        header.addView(newBtn);
        card.addView(header);

        HorizontalScrollView hsv = new HorizontalScrollView(activity);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(activity);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(dp(activity, 14), 0, dp(activity, 14), dp(activity, 12));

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
                lp.rightMargin = dp(activity, 8);
                strip.addView(chip, lp);
            }
            if (st.findCustomTheme(draftHolder[0].id) != null) {
                TextView delChip = createChip(activity, p, mediumTf, Translator.get(Keys.DesignCustomDeleteTheme), false);
                delChip.setTextColor(Color.rgb(229, 72, 77));
                delChip.setOnClickListener(v -> {
                    DesignConfig.deleteCustomTheme(draftHolder[0].id);
                    DesignConfig.State next = DesignConfig.getState();
                    draftHolder[0] = !next.customThemes.isEmpty()
                            ? next.customThemes.get(0).copy()
                            : CustomThemeSpec.createVietnamNonLaStarter();
                    rebuildAll.run();
                    if (onDesignApplied != null) onDesignApplied.run();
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
            Typeface mediumTf,
            boolean rtl,
            Handler mainHandler,
            CustomThemeSpec[] draftHolder,
            Runnable refreshPreview,
            Runnable rebuildAll) {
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

        // B. Base Material chips
        card.addView(CreditsSheet.createDivider(activity, p));
        card.addView(createMiniLabel(activity, p, rtl, Translator.get(Keys.DesignSurfaceMaterial)));
        LinearLayout matStrip = new LinearLayout(activity);
        matStrip.setOrientation(LinearLayout.HORIZONTAL);
        matStrip.setPadding(dp(activity, 14), 0, dp(activity, 14), dp(activity, 10));
        SurfaceMaterial curMat = spec.resolveMaterial();
        for (SurfaceMaterial m : SurfaceMaterial.values()) {
            TextView chip = createChip(activity, p, mediumTf, Translator.get(m.labelKey), m == curMat);
            chip.setOnClickListener(v -> {
                spec.material = m.slug;
                rebuildAll.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(activity, 3), 0, dp(activity, 3), 0);
            matStrip.addView(chip, lp);
        }
        card.addView(matStrip);

        // C. Accent & Secondary Color Swatches + Custom Hex tap
        card.addView(CreditsSheet.createDivider(activity, p));
        card.addView(buildColorSwatchSection(activity, p, mediumTf, rtl,
                Translator.get(Keys.DesignCustomAccentColor),
                spec.accentLight, ACCENT_SWATCHES, hex -> {
                    spec.accentLight = hex;
                    spec.accentDark = ContrastGuard.toRgbHex(
                            ContrastGuard.blend(ContrastGuard.parseHexColor(hex, 0xFF58A6FF), 0xFFFFFFFF, 0.25f));
                    spec.particleColorLight = hex;
                    spec.particleColorDark = spec.accentDark;
                    rebuildAll.run();
                }));

        card.addView(buildColorSwatchSection(activity, p, mediumTf, rtl,
                Translator.get(Keys.DesignCustomSecondaryColor),
                spec.secondaryLight, SECONDARY_SWATCHES, hex -> {
                    spec.secondaryLight = hex;
                    spec.secondaryDark = ContrastGuard.toRgbHex(
                            ContrastGuard.blend(ContrastGuard.parseHexColor(hex, 0xFFA78BFA), 0xFFFFFFFF, 0.25f));
                    rebuildAll.run();
                }));

        // D. Corner Roundness Slider (70% .. 135%)
        card.addView(CreditsSheet.createDivider(activity, p));
        int cornerPct = Math.round(spec.cornerScale * 100f);
        LinearLayout cornerBox = new LinearLayout(activity);
        cornerBox.setOrientation(LinearLayout.VERTICAL);
        cornerBox.setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 6));
        LinearLayout cornerTop = new LinearLayout(activity);
        cornerTop.setOrientation(LinearLayout.HORIZONTAL);
        TextView cLbl = new TextView(activity);
        cLbl.setText(Translator.get(Keys.DesignCustomCornerScale));
        cLbl.setTextColor(p.textPrimary);
        cLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        final TextView cVal = new TextView(activity);
        cVal.setText(cornerPct + "%");
        cVal.setTextColor(p.accentBlue);
        cVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        cVal.setTypeface(mediumTf);
        cornerTop.addView(cLbl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        cornerTop.addView(cVal);
        cornerBox.addView(cornerTop);
        UiDesign.UiSliderView cornerSlider = new UiDesign.UiSliderView(activity, p, 70, 135, 5, cornerPct, rtl);
        cornerSlider.setOnValueChangeListener((v, fromUser, finished) -> {
            cVal.setText(v + "%");
            spec.cornerScale = v / 100f;
            refreshPreview.run();
        });
        cornerBox.addView(cornerSlider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 32)));
        card.addView(cornerBox);

        // E. Base Header & Emblem Motif selector
        card.addView(CreditsSheet.createDivider(activity, p));
        card.addView(createMiniLabel(activity, p, rtl, Translator.get(Keys.DesignCustomBaseAtmosphere)));
        HorizontalScrollView motifScroll = new HorizontalScrollView(activity);
        motifScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout motifStrip = new LinearLayout(activity);
        motifStrip.setOrientation(LinearLayout.HORIZONTAL);
        motifStrip.setPadding(dp(activity, 14), 0, dp(activity, 14), dp(activity, 10));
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
            lp.rightMargin = dp(activity, 6);
            motifStrip.addView(chip, lp);
        }
        motifScroll.addView(motifStrip);
        card.addView(motifScroll);

        // F. Particle Shape selector
        card.addView(CreditsSheet.createDivider(activity, p));
        card.addView(createMiniLabel(activity, p, rtl, Translator.get(Keys.DesignParticleShape)));
        HorizontalScrollView partScroll = new HorizontalScrollView(activity);
        partScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout partStrip = new LinearLayout(activity);
        partStrip.setOrientation(LinearLayout.HORIZONTAL);
        partStrip.setPadding(dp(activity, 14), 0, dp(activity, 14), dp(activity, 10));
        ParticleShape curShape = spec.resolveParticleShape();
        for (ParticleShape sh : ParticleShape.values()) {
            TextView chip = createChip(activity, p, mediumTf, Translator.get(sh.labelKey), sh == curShape);
            chip.setOnClickListener(v -> {
                spec.particleShape = sh.id;
                rebuildAll.run();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = dp(activity, 6);
            partStrip.addView(chip, lp);
        }
        partScroll.addView(partStrip);
        card.addView(partScroll);

        // G. Attach Custom Badge & Header Banner Images (compressed via native Android 12+ WEBP_LOSSY <= 96 KB)
        card.addView(CreditsSheet.createDivider(activity, p));
        card.addView(createImageAttachRow(activity, p, rtl,
                Translator.get(Keys.DesignCustomAttachBadge),
                spec.hasBadgeImage(),
                () -> pickAndCompressImage(activity, mainHandler,
                        CustomThemeCodec.MAX_BADGE_DIM_PX, CustomThemeCodec.MAX_BADGE_DIM_PX,
                        b64 -> {
                            spec.badgeImageWebpBase64 = b64;
                            rebuildAll.run();
                        }),
                () -> {
                    spec.badgeImageWebpBase64 = "";
                    rebuildAll.run();
                }));

        card.addView(CreditsSheet.createDivider(activity, p));
        card.addView(createImageAttachRow(activity, p, rtl,
                Translator.get(Keys.DesignCustomAttachBanner),
                spec.hasHeaderBanner(),
                () -> pickAndCompressImage(activity, mainHandler,
                        CustomThemeCodec.MAX_BANNER_WIDTH_PX, CustomThemeCodec.MAX_BANNER_HEIGHT_PX,
                        b64 -> {
                            spec.headerBannerWebpBase64 = b64;
                            rebuildAll.run();
                        }),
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
        box.setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 6));

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView lbl = new TextView(activity);
        lbl.setText(label);
        lbl.setTextColor(p.textPrimary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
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
        row.setPadding(0, dp(activity, 8), 0, dp(activity, 4));
        int currentColor = ContrastGuard.parseHexColor(currentHex, 0xFF007AFF);
        for (int swatch : swatches) {
            boolean sel = (swatch & 0x00FFFFFF) == (currentColor & 0x00FFFFFF);
            FrameLayout cell = new FrameLayout(activity);
            View dot = new View(activity);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(swatch);
            if (sel) {
                bg.setStroke(dp(activity, 2.5f), p.textPrimary);
            }
            dot.setBackground(bg);
            FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(dp(activity, 26), dp(activity, 26), Gravity.CENTER);
            cell.addView(dot, dLp);
            cell.setOnClickListener(v -> onPick.accept(ContrastGuard.toRgbHex(swatch)));
            row.addView(cell, new LinearLayout.LayoutParams(0, dp(activity, 32), 1f));
        }
        box.addView(row);
        return box;
    }

    private static LinearLayout createImageAttachRow(
            Activity activity, UiDesign.Palette p, boolean rtl,
            String title, boolean hasImage, Runnable onPick, Runnable onClear) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 16), dp(activity, 11), dp(activity, 12), dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onPick.run());

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tTv = new TextView(activity);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        textCol.addView(tTv);
        if (hasImage) {
            TextView sub = new TextView(activity);
            sub.setText(Translator.get(Keys.DesignCustomImageAttached));
            sub.setTextColor(p.accentBlue);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            textCol.addView(sub);
        }
        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (hasImage) {
            TextView clearBtn = new TextView(activity);
            clearBtn.setText(Translator.get(Keys.DesignCustomClearImage));
            clearBtn.setTextColor(Color.rgb(229, 72, 77));
            clearBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            clearBtn.setPadding(dp(activity, 10), dp(activity, 6), dp(activity, 10), dp(activity, 6));
            clearBtn.setOnClickListener(v -> onClear.run());
            row.addView(clearBtn);
        }
        return row;
    }

    private static void pickAndCompressImage(
            Activity activity, Handler mainHandler, int maxW, int maxH,
            java.util.function.Consumer<String> onEncoded) {
        UiFilePicker.openDocument(activity, "image/*", null, uri -> {
            if (uri == null) return;
            MessageStorage.getStorage().post(() -> {
                String encoded = "";
                try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                    if (is != null) {
                        Bitmap bmp = BitmapFactory.decodeStream(is);
                        if (bmp != null) {
                            try {
                                encoded = CustomThemeCodec.encodeBitmapToWebpBase64(bmp, maxW, maxH);
                            } finally {
                                if (!bmp.isRecycled()) bmp.recycle();
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
                final String result = encoded;
                mainHandler.post(() -> {
                    if (activity.isFinishing()) return;
                    if (result.isEmpty()) {
                        Toast.makeText(activity, Translator.get(Keys.DesignCustomImageFailed), Toast.LENGTH_SHORT).show();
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
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        row.setOnClickListener(v -> onClick.run());

        TextView tTv = new TextView(ctx);
        tTv.setText(title);
        tTv.setTextColor(p.textPrimary);
        tTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);

        TextView vTv = new TextView(ctx);
        vTv.setText(value);
        vTv.setTextColor(p.accentBlue);
        vTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        vTv.setSingleLine(true);
        vTv.setEllipsize(TextUtils.TruncateAt.END);
        vTv.setMaxWidth(dp(ctx, 180));

        row.addView(tTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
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
        tv.setPadding(dp(ctx, 16), dp(ctx, 8), dp(ctx, 16), dp(ctx, 6));
        return tv;
    }

    private static TextView createChip(Context ctx, UiDesign.Palette p, Typeface tf, String text, boolean selected) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(selected ? p.accentBlue : p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        tv.setTypeface(selected ? tf : Typeface.DEFAULT);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 6));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(ctx, 10));
        bg.setColor(selected ? p.accentSoft : p.pillFillTop);
        bg.setStroke(Math.max(1, dp(ctx, 0.8f)), selected ? p.accentBlue : p.divider);
        tv.setBackground(bg);
        return tv;
    }

    private static void copyToClipboard(Context ctx, String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText(label, text));
            }
        } catch (Throwable ignored) {}
    }

    private static String readClipboardText(Context ctx) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                ClipData cd = cm.getPrimaryClip();
                if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null) {
                    return cd.getItemAt(0).getText().toString();
                }
            }
        } catch (Throwable ignored) {}
        return null;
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
                .setPositiveButton(Translator.get(Keys.DesignCustomSaveApply), () -> {
                    if (onConfirm != null) {
                        onConfirm.accept(et.getText() != null ? et.getText().toString() : "");
                    }
                })
                .show();
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
