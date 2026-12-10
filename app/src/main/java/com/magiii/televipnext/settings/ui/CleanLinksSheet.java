package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.features.privacy.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.ClearUrlsRuleEngine;
import com.magiii.televipnext.features.privacy.LinkPreviewFixer;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Bottom sheet for configuring Clean Tracking Links, Redirect Unwrapping, ClearURLs rules file,
 * External Browser, No Auto Sign-In, Safe Link Preview, and Social Link Preview Fixer.
 */
final class CleanLinksSheet {

    private CleanLinksSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CleanTrackingLinks), 0.88f, 640);
            LinearLayout content = sheet.content;

            final CleanLinksConfig.State state = CleanLinksConfig.load().copy();

            LinearLayout toggleCard = UiSheetComponents.createCard(activity, p);
            LinearLayout optionsCard = UiSheetComponents.createCard(activity, p);
            LinearLayout clearUrlsCard = UiSheetComponents.createCard(activity, p);

            Runnable persistAndRefresh = () -> {
                CleanLinksConfig.save(state);
                float alpha = state.enabled ? 1.0f : 0.55f;
                optionsCard.setAlpha(alpha);
                clearUrlsCard.setAlpha(alpha);
                if (onChanged != null) onChanged.run();
            };

            // 1. Master Toggle Card
            UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, toggleCard,
                    Translator.get(Keys.CleanTrackingLinks), null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh, false);
            UiSheetComponents.addCardHint(activity, p, rtl, toggleCard,
                    Translator.get(Keys.CleanTrackingLinksHint));
            content.addView(toggleCard, UiSheetComponents.matchWrap());

            // 2. Cleaning, Routing & Preview Options Card
            optionsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksOptionsSection),
                    Color.rgb(139, 107, 255), UiDesign.ICON_GHOST));

            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksIncoming), Translator.get(Keys.CleanLinksIncomingDesc),
                    () -> state.cleanIncomingOpen, v -> state.cleanIncomingOpen = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksOutgoing), Translator.get(Keys.CleanLinksOutgoingDesc),
                    () -> state.cleanOutgoingSend, v -> state.cleanOutgoingSend = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksUnwrapRedirects), Translator.get(Keys.CleanLinksUnwrapRedirectsDesc),
                    () -> state.unwrapRedirects, v -> state.unwrapRedirects = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksSafePreview), Translator.get(Keys.CleanLinksSafePreviewDesc),
                    () -> state.safeLinkPreview, v -> state.safeLinkPreview = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksClipboard), Translator.get(Keys.CleanLinksClipboardDesc),
                    () -> state.cleanClipboardCopy, v -> state.cleanClipboardCopy = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksPaste), Translator.get(Keys.CleanLinksPasteDesc),
                    () -> state.cleanOnPaste, v -> state.cleanOnPaste = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksOpenExternal), Translator.get(Keys.CleanLinksOpenExternalDesc),
                    () -> state.openLinksExternally, v -> state.openLinksExternally = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksNoAutoSignIn), Translator.get(Keys.CleanLinksNoAutoSignInDesc),
                    () -> state.noTelegramAutoSignIn, v -> state.noTelegramAutoSignIn = v,
                    persistAndRefresh, true);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, optionsCard,
                    Translator.get(Keys.CleanLinksFixPreviews), Translator.get(Keys.CleanLinksFixPreviewsDesc),
                    () -> state.fixLinkPreviews, v -> state.fixLinkPreviews = v,
                    persistAndRefresh, true);

            TextView editRulesBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksPreviewRulesBtn), UiSheetComponents.BUTTON_SECONDARY);
            editRulesBtn.setOnClickListener(v -> showPreviewRulesDialog(activity, p, state, persistAndRefresh));
            LinearLayout.LayoutParams rulesBtnLp = UiSheetComponents.matchWrap();
            int pad = UiSheetComponents.dp(activity, 14);
            rulesBtnLp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, pad);
            optionsCard.addView(editRulesBtn, rulesBtnLp);

            content.addView(optionsCard, UiSheetComponents.topMarginLp(activity, 12));

            // 3. ClearURLs Custom Rules File Card
            clearUrlsCard.addView(CreditsSheet.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksClearUrlsSection),
                    Color.rgb(42, 196, 155), UiDesign.ICON_GHOST));

            TextView statusTv = new TextView(activity);
            statusTv.setTextColor(p.textSecondary);
            statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            statusTv.setPadding(pad, UiSheetComponents.dp(activity, 8), pad, UiSheetComponents.dp(activity, 4));
            Runnable refreshClearUrlsStatus = () -> {
                ClearUrlsRuleEngine.RuleSet rs = ClearUrlsRuleEngine.getCustomRuleSet();
                if (rs == null || rs.isEmpty()) {
                    statusTv.setText(Translator.get(Keys.CleanLinksClearUrlsStatusBuiltin));
                } else {
                    statusTv.setText(Translator.get(
                            Keys.CleanLinksClearUrlsStatusCustom,
                            String.valueOf(rs.providers.size()),
                            String.valueOf(rs.loadedPatternCount),
                            String.valueOf(rs.skippedUnsafeCount)));
                }
            };
            refreshClearUrlsStatus.run();
            clearUrlsCard.addView(statusTv, UiSheetComponents.matchWrap());

            LinearLayout btnRow = new LinearLayout(activity);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setPadding(pad, UiSheetComponents.dp(activity, 6), pad, pad);

            TextView importBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksClearUrlsImport), UiSheetComponents.BUTTON_PRIMARY);
            importBtn.setOnClickListener(v -> UiFilePicker.openDocument(
                    activity, "*/*", new String[]{"application/json", "text/plain"}, uri -> {
                        if (uri == null) return;
                        String json = readUriUtf8(activity, uri, 2 * 1024 * 1024);
                        if (json == null) {
                            Toast.makeText(activity, Translator.get(Keys.CleanLinksClearUrlsInvalid), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        ClearUrlsRuleEngine.RuleSet parsed = ClearUrlsRuleEngine.parseClearUrlsJson(json);
                        if (parsed.isEmpty()) {
                            Toast.makeText(activity, Translator.get(Keys.CleanLinksClearUrlsInvalid), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        CleanLinksConfig.saveCustomClearUrlsJson(json);
                        refreshClearUrlsStatus.run();
                        Toast.makeText(activity,
                                Translator.get(Keys.CleanLinksClearUrlsLoaded,
                                        String.valueOf(parsed.providers.size()),
                                        String.valueOf(parsed.skippedUnsafeCount)),
                                Toast.LENGTH_SHORT).show();
                    }));

            TextView resetBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksClearUrlsReset), UiSheetComponents.BUTTON_SECONDARY);
            resetBtn.setOnClickListener(v -> {
                CleanLinksConfig.saveCustomClearUrlsJson("");
                refreshClearUrlsStatus.run();
            });

            LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            b1Lp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            btnRow.addView(importBtn, b1Lp);
            btnRow.addView(resetBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            clearUrlsCard.addView(btnRow, UiSheetComponents.matchWrap());

            content.addView(clearUrlsCard, UiSheetComponents.topMarginLp(activity, 12));

            float alpha = state.enabled ? 1.0f : 0.55f;
            optionsCard.setAlpha(alpha);
            clearUrlsCard.setAlpha(alpha);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void showPreviewRulesDialog(
            Activity activity, UiDesign.Palette p, CleanLinksConfig.State state, Runnable onSaved) {
        EditText edit = new EditText(activity);
        edit.setText(state.linkPreviewRules != null ? state.linkPreviewRules : LinkPreviewFixer.DEFAULT_RULES);
        edit.setTextColor(p.textPrimary);
        edit.setHintTextColor(p.textSecondary);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        edit.setTypeface(Typeface.MONOSPACE);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setMinLines(6);
        edit.setGravity(Gravity.TOP | Gravity.START);

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.CleanLinksPreviewRulesBtn))
                .setMessage(Translator.get(Keys.CleanLinksPreviewRulesHint))
                .setView(edit)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    String text = edit.getText() != null ? edit.getText().toString().trim() : "";
                    state.linkPreviewRules = text.isEmpty() ? LinkPreviewFixer.DEFAULT_RULES : text;
                    if (onSaved != null) onSaved.run();
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    private static String readUriUtf8(Context ctx, Uri uri, int maxBytes) {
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
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
