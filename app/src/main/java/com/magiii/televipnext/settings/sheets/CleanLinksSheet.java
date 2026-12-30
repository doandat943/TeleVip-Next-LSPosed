package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.privacy.links.ClearUrlsRuleEngine;
import com.magiii.televipnext.features.privacy.links.LinkPreviewFixer;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for configuring Clean Tracking Links, Redirect Unwrapping, ClearURLs rules file,
 * No Auto Sign-In, Safe Link Preview, and Social Link Preview Fixer.
 */
public final class CleanLinksSheet {

    private static final UiOptionSpec OPT_INCOMING =
            UiOptionSpec.of("Incoming", Keys.CleanLinksIncoming, Keys.CleanLinksIncomingDesc);
    private static final UiOptionSpec OPT_OUTGOING =
            UiOptionSpec.of("Outgoing", Keys.CleanLinksOutgoing, Keys.CleanLinksOutgoingDesc);
    private static final UiOptionSpec OPT_UNWRAP_REDIRECTS =
            UiOptionSpec.of("UnwrapRedirects", Keys.CleanLinksUnwrapRedirects, Keys.CleanLinksUnwrapRedirectsDesc);
    private static final UiOptionSpec OPT_CLIPBOARD =
            UiOptionSpec.of("Clipboard", Keys.CleanLinksClipboard, Keys.CleanLinksClipboardDesc);
    private static final UiOptionSpec OPT_PASTE =
            UiOptionSpec.of("Paste", Keys.CleanLinksPaste, Keys.CleanLinksPasteDesc);
    private static final UiOptionSpec OPT_NO_AUTO_SIGN_IN =
            UiOptionSpec.of("NoAutoSignIn", Keys.CleanLinksNoAutoSignIn, Keys.CleanLinksNoAutoSignInDesc);
    private static final UiOptionSpec OPT_SAFE_PREVIEW =
            UiOptionSpec.of("SafePreview", Keys.CleanLinksSafePreview, Keys.CleanLinksSafePreviewDesc);
    private static final UiOptionSpec OPT_WARN_MISMATCHED =
            UiOptionSpec.of("WarnMismatched", Keys.CleanLinksWarnMismatched, Keys.CleanLinksWarnMismatchedDesc);
    private static final UiOptionSpec OPT_FIX_PREVIEWS =
            UiOptionSpec.of("FixPreviews", Keys.CleanLinksFixPreviews, Keys.CleanLinksFixPreviewsDesc);
    private static final UiOptionSpec OPT_PREVIEW_RULES =
            UiOptionSpec.of("PreviewRules", Keys.CleanLinksPreviewRules);
    private static final UiOptionSpec OPT_CLEAR_URLS =
            UiOptionSpec.of("ClearUrls", Keys.CleanLinksClearUrlsSection);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.CleanLinks, UiSheetSpec.TAB_PRIVACY, Keys.PrivacyProtectionSettings)
            .keywords("clean url link tracker utm fbclid si shortener preview bit.ly redirect privacy clearurls browser login phishing mismatch spoof bidi punycode homograph fixupx fxtwitter kkinstagram vxtiktok rxddit")
            .options(
                    OPT_INCOMING,
                    OPT_OUTGOING,
                    OPT_UNWRAP_REDIRECTS,
                    OPT_CLIPBOARD,
                    OPT_PASTE,
                    OPT_NO_AUTO_SIGN_IN,
                    OPT_SAFE_PREVIEW,
                    OPT_WARN_MISMATCHED,
                    OPT_FIX_PREVIEWS,
                    OPT_PREVIEW_RULES,
                    OPT_CLEAR_URLS)
            .build();

    private CleanLinksSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            AtomicBoolean dismissed = new AtomicBoolean(false);
            AtomicBoolean importing = new AtomicBoolean(false);

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinks), 0.88f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                UiFilePicker.clearPendingCallback();
            });
            LinearLayout content = sheet.content;

            final CleanLinksConfig.State state = CleanLinksConfig.load().copy();

            LinearLayout cleaningCard = ui.card();
            LinearLayout previewsCard = ui.card();
            LinearLayout clearUrlsCard = ui.card();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final TextView[] rulesValueRef = new TextView[1];
            Runnable persistAndRefresh = () -> {
                CleanLinksConfig.save(state);
                if (rulesValueRef[0] != null) {
                    rulesValueRef[0].setText(formatPreviewRuleCount(state));
                }
                ui.applyEnabledAlpha(state.enabled, cleaningCard, previewsCard, clearUrlsCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.master(
                    Keys.CleanLinks, null,
                    () -> state.enabled, v -> state.enabled = v, persistAndRefresh);

            ui.sectionHeader(cleaningCard, Keys.CleanLinksOptionsSection,
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_CONNECTIONS);

            ui.toggle(cleaningCard, OPT_INCOMING,
                    () -> state.cleanIncomingOpen, v -> { if (v) ensureMasterEnabled.run(); state.cleanIncomingOpen = v; },
                    persistAndRefresh);
            ui.toggle(cleaningCard, OPT_OUTGOING,
                    () -> state.cleanOutgoingSend, v -> { if (v) ensureMasterEnabled.run(); state.cleanOutgoingSend = v; },
                    persistAndRefresh);
            ui.toggle(cleaningCard, OPT_UNWRAP_REDIRECTS,
                    () -> state.unwrapRedirects, v -> { if (v) ensureMasterEnabled.run(); state.unwrapRedirects = v; },
                    persistAndRefresh);
            ui.toggle(cleaningCard, OPT_CLIPBOARD,
                    () -> state.cleanClipboardCopy, v -> { if (v) ensureMasterEnabled.run(); state.cleanClipboardCopy = v; },
                    persistAndRefresh);
            ui.toggle(cleaningCard, OPT_PASTE,
                    () -> state.cleanOnPaste, v -> { if (v) ensureMasterEnabled.run(); state.cleanOnPaste = v; },
                    persistAndRefresh);
            content.addView(cleaningCard, UiSheetComponents.matchWrap());

            ui.sectionHeader(previewsCard, Keys.CleanLinksPreviewsSection,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_CONNECTIONS);

            ui.toggle(previewsCard, OPT_NO_AUTO_SIGN_IN,
                    () -> state.noTelegramAutoSignIn, v -> { if (v) ensureMasterEnabled.run(); state.noTelegramAutoSignIn = v; },
                    persistAndRefresh);
            ui.toggle(previewsCard, OPT_SAFE_PREVIEW,
                    () -> state.safeLinkPreview, v -> { if (v) ensureMasterEnabled.run(); state.safeLinkPreview = v; },
                    persistAndRefresh);
            ui.toggle(previewsCard, OPT_WARN_MISMATCHED,
                    () -> state.warnMismatchedLinks, v -> { if (v) ensureMasterEnabled.run(); state.warnMismatchedLinks = v; },
                    persistAndRefresh);
            ui.toggle(previewsCard, OPT_FIX_PREVIEWS,
                    () -> state.fixLinkPreviews, v -> { if (v) ensureMasterEnabled.run(); state.fixLinkPreviews = v; },
                    persistAndRefresh);
            rulesValueRef[0] = ui.value(
                    previewsCard,
                    OPT_PREVIEW_RULES,
                    formatPreviewRuleCount(state),
                    () -> showPreviewRulesDialog(activity, p, state, persistAndRefresh),
                    true);
            content.addView(previewsCard, UiSheetComponents.topMarginLp(activity, 12));

            int pad = UiSheetComponents.dp(activity, 14);
            ui.sectionHeader(clearUrlsCard, Keys.CleanLinksClearUrlsSection,
                    Color.rgb(42, 196, 155), UiVectorIcons.ICON_VAULT);

            TextView statusTv = new TextView(activity);
            statusTv.setTextColor(p.textSecondary);
            statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            statusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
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
            importBtn.setTextColor(p.tokens.onAccentText);
            importBtn.setOnClickListener(v -> {
                if (importing.get()) return;
                UiFilePicker.openDocument(
                        activity, "*/*", new String[]{"application/json", "text/plain"}, uri -> {
                            if (uri == null || !importing.compareAndSet(false, true)) return;
                            importBtn.setEnabled(false);
                            importBtn.setAlpha(0.55f);
                            ModuleStorage.getStorage().post(() -> {
                                String json = readUriUtf8(activity, uri, 2 * 1024 * 1024);
                                ClearUrlsRuleEngine.RuleSet parsed = json != null
                                        ? ClearUrlsRuleEngine.parseClearUrlsJson(json)
                                        : null;
                                boolean valid = parsed != null && !parsed.isEmpty();
                                if (valid) {
                                    CleanLinksConfig.saveCustomClearUrlsJson(json, parsed);
                                }
                                final int provCount = valid ? parsed.providers.size() : 0;
                                final int skipCount = valid ? parsed.skippedUnsafeCount : 0;
                                MainThread.post(() -> {
                                    importing.set(false);
                                    importBtn.setEnabled(true);
                                    importBtn.setAlpha(1f);
                                    if (dismissed.get() || activity.isFinishing()) return;
                                    if (!valid) {
                                        sheet.showToast(Translator.get(Keys.CleanLinksClearUrlsInvalid));
                                        return;
                                    }
                                    ensureMasterEnabled.run();
                                    persistAndRefresh.run();
                                    refreshClearUrlsStatus.run();
                                    sheet.showToast(Translator.get(Keys.CleanLinksClearUrlsLoaded,
                                            String.valueOf(provCount),
                                            String.valueOf(skipCount)));
                                });
                            });
                        });
            });

            TextView resetBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(Keys.CleanLinksClearUrlsReset), UiSheetComponents.BUTTON_SECONDARY);
            resetBtn.setOnClickListener(v -> {
                ClearUrlsRuleEngine.RuleSet rs = ClearUrlsRuleEngine.getCustomRuleSet();
                if (rs == null || rs.isEmpty()) {
                    sheet.showToast(Translator.get(Keys.CleanLinksClearUrlsStatusBuiltin));
                    return;
                }
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.CleanLinksClearUrlsReset))
                        .setMessage(Translator.get(Keys.CleanLinksClearUrlsResetConfirm))
                        .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                            if (dismissed.get()) return;
                            ModuleStorage.getStorage().post(() -> {
                                CleanLinksConfig.saveCustomClearUrlsJson("", null);
                                MainThread.post(() -> {
                                    if (dismissed.get() || activity.isFinishing()) return;
                                    refreshClearUrlsStatus.run();
                                    sheet.showToast(Translator.get(Keys.CleanLinksClearUrlsStatusBuiltin));
                                });
                            });
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
            });

            LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            b1Lp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            btnRow.addView(importBtn, b1Lp);
            btnRow.addView(resetBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            clearUrlsCard.addView(btnRow, UiSheetComponents.matchWrap());
            ui.bind(importBtn, Keys.CleanLinksClearUrlsImport);
            ui.bind(resetBtn, Keys.CleanLinksClearUrlsReset);
            ui.bind(clearUrlsCard, OPT_CLEAR_URLS);

            content.addView(clearUrlsCard, UiSheetComponents.topMarginLp(activity, 12));

            ui.applyEnabledAlpha(state.enabled, cleaningCard, previewsCard, clearUrlsCard);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String formatPreviewRuleCount(CleanLinksConfig.State state) {
        String raw = state != null && state.linkPreviewRules != null
                ? state.linkPreviewRules
                : LinkPreviewFixer.DEFAULT_RULES;
        return String.valueOf(LinkPreviewFixer.parseRules(raw).size());
    }

    private static void showPreviewRulesDialog(
            Activity activity, UiDesign.Palette p, CleanLinksConfig.State state, Runnable onSaved) {
        EditText edit = UiDialog.createMultilineEditText(
                activity, LinkPreviewFixer.DEFAULT_RULES, 6, true);
        edit.setText(state.linkPreviewRules != null ? state.linkPreviewRules : LinkPreviewFixer.DEFAULT_RULES);

        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.CleanLinksPreviewRules))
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
