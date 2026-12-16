package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.connections.proxy.ProxyScraper;
import com.magiii.televipnext.features.connections.proxy.ProxyScraperConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Configuration bottom sheet for Proxy Scraper: toggles the feature live and provides
 * an inline channel composer with one-tap clipboard paste, live MTProto channel/proxy
 * verification before saving, and one-tap pruning of dead or non-proxy channels.
 */
public final class ProxyScraperSheet {

    private static final UiOptionSpec OPT_MAX_COUNT =
            UiOptionSpec.of("MaxCount", Keys.ProxyScraperMaxCountTitle);
    private static final UiOptionSpec OPT_FETCH_MODE =
            UiOptionSpec.of("FetchMode", Keys.ProxyScraperFetchModeTitle);
    private static final UiOptionSpec OPT_ADD_CHANNEL =
            UiOptionSpec.of("AddChannel", Keys.ProxyScraperAddChannel);
    private static final UiOptionSpec OPT_VERIFY_ALL =
            UiOptionSpec.of("VerifyAll", Keys.ProxyScraperVerifyAll);
    private static final UiOptionSpec OPT_SOURCES =
            UiOptionSpec.of("Sources", Keys.ProxyScraperSources);
    private static final UiOptionSpec OPT_SOURCES_RESET =
            UiOptionSpec.of("SourcesReset", Keys.ProxyScraperSourcesReset);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.ProxyScraper, UiSheetSpec.TAB_TOOLS, Keys.ConnectionsSettings)
            .keywords("mtproto channel proxy scraper kenh")
            .options(
                    OPT_MAX_COUNT,
                    OPT_FETCH_MODE,
                    OPT_ADD_CHANNEL,
                    OPT_VERIFY_ALL,
                    OPT_SOURCES,
                    OPT_SOURCES_RESET)
            .build();

    private ProxyScraperSheet() {}

    public static void show(Context ctx, Runnable onChanged) {
        show(ctx, UiDesign.Palette.of(Theme.isLight()), onChanged);
    }

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            int errorColor = p.tokens.dangerRed;
            AtomicBoolean dismissed = new AtomicBoolean(false);
            AtomicBoolean busy = new AtomicBoolean(false);
            ProxyScraper.VerifyHandle[] activeHandle = new ProxyScraper.VerifyHandle[1];

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ProxyScraper), 0.90f, 720)
                    .setStartExpanded(true);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();

            LinearLayout content = sheet.content;

            LinearLayout toggleCard = ui.card();

            LinearLayout optionsCard = ui.card();
            ui.sectionHeader(optionsCard, Keys.ProxyScraperOptionsTitle,
                    Color.rgb(175, 82, 222), UiVectorIcons.ICON_SPARKLES);

            LinearLayout sourcesCard = ui.card();

            LinearLayout headerRow = UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.ProxyScraperSources),
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_CONNECTIONS);
            TextView countTv = new TextView(activity);
            countTv.setTextColor(p.textMuted);
            countTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            countTv.setTypeface(mediumTf);
            View spacer = new View(activity);
            LinearLayout.LayoutParams spacerLp = new LinearLayout.LayoutParams(0, 1, 1f);
            if (rtl) {
                headerRow.addView(spacer, 0, spacerLp);
                headerRow.addView(countTv, 0);
            } else {
                headerRow.addView(spacer, spacerLp);
                headerRow.addView(countTv);
            }
            sourcesCard.addView(headerRow);
            sourcesCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout composerBox = new LinearLayout(activity);
            composerBox.setOrientation(LinearLayout.VERTICAL);
            composerBox.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12));

            LinearLayout inputPill = new LinearLayout(activity);
            inputPill.setOrientation(LinearLayout.HORIZONTAL);
            inputPill.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            inputPill.setGravity(Gravity.CENTER_VERTICAL);
            inputPill.setMinimumHeight(UiSheetComponents.dp(activity, 44));
            inputPill.setPaddingRelative(
                    UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 2),
                    UiSheetComponents.dp(activity, 4),
                    UiSheetComponents.dp(activity, 2));
            inputPill.setBackground(UiDesign.createInsetSurfaceDrawable(
                    p, UiSheetComponents.dp(activity, p.usesFloatingChrome ? 14f : 10f)));

            EditText inputEt = new EditText(activity);
            inputEt.setBackground(null);
            inputEt.setHint("@" + ProxyScraperConfig.DEFAULT_CHANNEL_USERNAME);
            inputEt.setTextColor(p.textPrimary);
            inputEt.setHintTextColor(p.textMuted);
            inputEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            inputEt.setSingleLine(true);
            inputEt.setImeOptions(EditorInfo.IME_ACTION_DONE);
            inputEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            inputEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            inputEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            inputEt.setPadding(UiSheetComponents.dp(activity, 2), UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 2), UiSheetComponents.dp(activity, 8));

            ImageView clearBtn = new ImageView(activity);
            clearBtn.setImageDrawable(UiVectorIcons.closeIcon(p.textSecondary));
            clearBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
            int clearPad = UiSheetComponents.dp(activity, 12);
            clearBtn.setPadding(clearPad, clearPad, clearPad, clearPad);
            clearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 20)));
            clearBtn.setVisibility(View.GONE);

            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            etLp.setMarginEnd(UiSheetComponents.dp(activity, 4));
            LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
            inputPill.addView(inputEt, etLp);
            inputPill.addView(clearBtn, clearLp);
            composerBox.addView(inputPill, UiSheetComponents.matchWrap());

            float btnRadius = UiSheetComponents.dp(activity, p.usesFloatingChrome ? 12f : 9f);
            LinearLayout actionRow = new LinearLayout(activity);
            actionRow.setOrientation(LinearLayout.HORIZONTAL);
            actionRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            actionRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView pasteBtn = new TextView(activity);
            pasteBtn.setText(Translator.get(Keys.ProxyScraperPaste));
            pasteBtn.setTextColor(p.textPrimary);
            pasteBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            pasteBtn.setTypeface(mediumTf);
            pasteBtn.setGravity(Gravity.CENTER);
            pasteBtn.setSingleLine(true);
            pasteBtn.setEllipsize(TextUtils.TruncateAt.END);
            pasteBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
            pasteBtn.setPadding(UiSheetComponents.dp(activity, 16), 0, UiSheetComponents.dp(activity, 16), 0);
            pasteBtn.setBackground(UiDesign.createPillDrawable(p, btnRadius));
            pasteBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, btnRadius));
            UiDesign.attachPressScale(pasteBtn);

            int onAccent = p.tokens.onAccentText;
            TextView addBtn = new TextView(activity);
            addBtn.setText(Translator.get(Keys.ProxyScraperAddChannel));
            addBtn.setTextColor(onAccent);
            addBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            addBtn.setTypeface(mediumTf);
            addBtn.setGravity(Gravity.CENTER);
            addBtn.setSingleLine(true);
            addBtn.setEllipsize(TextUtils.TruncateAt.END);
            addBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
            addBtn.setPadding(UiSheetComponents.dp(activity, 14), 0, UiSheetComponents.dp(activity, 14), 0);
            addBtn.setBackground(UiDesign.createPrimaryButtonDrawable(p, btnRadius));
            addBtn.setForeground(UiDesign.createPillRippleOverlay(
                    ContrastGuard.withAlpha(onAccent, 46), btnRadius));
            UiDesign.attachPressScale(addBtn);

            int btnH = UiSheetComponents.dp(activity, 42);
            LinearLayout.LayoutParams pasteLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, btnH);
            pasteLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(0, btnH, 1f);
            actionRow.addView(pasteBtn, pasteLp);
            actionRow.addView(addBtn, addLp);
            composerBox.addView(actionRow, UiSheetComponents.topMarginLp(activity, 8));

            TextView statusTv = new TextView(activity);
            statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            statusTv.setLineSpacing(UiSheetComponents.dp(activity, 2), 1.0f);
            statusTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            statusTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            statusTv.setVisibility(View.GONE);
            LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            statusLp.topMargin = UiSheetComponents.dp(activity, 7);
            composerBox.addView(statusTv, statusLp);

            sourcesCard.addView(composerBox, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout channelsContainer = new LinearLayout(activity);
            channelsContainer.setOrientation(LinearLayout.VERTICAL);
            sourcesCard.addView(channelsContainer, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            sourcesCard.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout verifyAllRow = new LinearLayout(activity);
            verifyAllRow.setOrientation(LinearLayout.HORIZONTAL);
            verifyAllRow.setGravity(Gravity.CENTER);
            verifyAllRow.setMinimumHeight(UiSheetComponents.dp(activity, 46));
            verifyAllRow.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10));
            verifyAllRow.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView verifyAllTv = new TextView(activity);
            verifyAllTv.setText(Translator.get(Keys.ProxyScraperVerifyAll));
            verifyAllTv.setTypeface(mediumTf);
            verifyAllTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            verifyAllRow.addView(verifyAllTv);
            sourcesCard.addView(verifyAllRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            sourcesCard.addView(UiSheetComponents.createDivider(activity, p));
            LinearLayout resetRow = new LinearLayout(activity);
            resetRow.setOrientation(LinearLayout.HORIZONTAL);
            resetRow.setGravity(Gravity.CENTER);
            resetRow.setMinimumHeight(UiSheetComponents.dp(activity, 46));
            resetRow.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 10));
            resetRow.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView resetTv = new TextView(activity);
            resetTv.setText(Translator.get(Keys.ProxyScraperSourcesReset));
            resetTv.setTypeface(mediumTf);
            resetTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            resetRow.addView(resetTv);
            sourcesCard.addView(resetRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final List<Runnable> chipSyncTasks = new ArrayList<>();
            final Runnable[] renderUiHolder = new Runnable[1];
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final Runnable ensureMasterEnabled = () -> {
                if (!ProxyScraperConfig.isEnabled()) {
                    ProxyScraperConfig.setEnabled(true);
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };
            final Runnable notifyChanged = () -> {
                renderUiHolder[0].run();
                if (onChanged != null) {
                    onChanged.run();
                }
            };

            final Runnable clearStatus = () -> {
                statusTv.setText("");
                statusTv.setVisibility(View.GONE);
            };

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            String[] countTitles = new String[ProxyScraperConfig.MAX_COUNT_OPTIONS.length];
            for (int i = 0; i < ProxyScraperConfig.MAX_COUNT_OPTIONS.length; i++) {
                countTitles[i] = String.valueOf(ProxyScraperConfig.MAX_COUNT_OPTIONS[i]);
            }
            chipSyncTasks.add(buildChipRow(
                    ui, optionsCard, OPT_MAX_COUNT,
                    countTitles,
                    ProxyScraperConfig.MAX_COUNT_OPTIONS,
                    ProxyScraperConfig::getMaxCount,
                    v -> {
                        ensureMasterEnabled.run();
                        ProxyScraperConfig.setMaxCount(v);
                    },
                    notifyChanged));

            optionsCard.addView(UiSheetComponents.createDivider(activity, p));
            chipSyncTasks.add(buildChipRow(
                    ui, optionsCard, OPT_FETCH_MODE,
                    new String[]{
                            Translator.get(Keys.ProxyScraperModeRoundRobin),
                            Translator.get(Keys.ProxyScraperModeSequential)
                    },
                    new int[]{
                            ProxyScraperConfig.MODE_ROUND_ROBIN,
                            ProxyScraperConfig.MODE_SEQUENTIAL
                    },
                    ProxyScraperConfig::getFetchMode,
                    v -> {
                        ensureMasterEnabled.run();
                        ProxyScraperConfig.setFetchMode(v);
                    },
                    notifyChanged));

            renderUiHolder[0] = () -> {
                for (Runnable sync : chipSyncTasks) {
                    sync.run();
                }
                boolean enabled = ProxyScraperConfig.isEnabled();
                boolean isBusy = busy.get();
                List<String> channels = ProxyScraperConfig.getChannels();
                float detailAlpha = enabled ? 1.0f : 0.55f;
                optionsCard.setAlpha(detailAlpha);
                sourcesCard.setAlpha(detailAlpha);
                countTv.setText(channels.size() + "/" + ProxyScraperConfig.MAX_SOURCE_CHANNELS);

                boolean canAdd = !isBusy && channels.size() < ProxyScraperConfig.MAX_SOURCE_CHANNELS;
                inputEt.setEnabled(!isBusy);
                pasteBtn.setEnabled(!isBusy);
                pasteBtn.setAlpha(isBusy ? 0.55f : 1.0f);
                addBtn.setEnabled(canAdd);
                addBtn.setAlpha(canAdd ? 1.0f : 0.55f);
                if (!isBusy) {
                    addBtn.setText(Translator.get(Keys.ProxyScraperAddChannel));
                    verifyAllTv.setText(Translator.get(Keys.ProxyScraperVerifyAll));
                }

                channelsContainer.removeAllViews();
                for (String ch : channels) {
                    channelsContainer.addView(UiSheetComponents.createDivider(activity, p));
                    boolean removable = !isBusy && ProxyScraperConfig.canRemoveChannel(channels, ch);
                    channelsContainer.addView(buildChannelRow(
                            activity, p, rtl, ch, removable, () -> {
                                if (busy.get()) return;
                                ProxyScraperConfig.removeChannel(ch);
                                ProxyScraper.refreshActiveInstances();
                                clearStatus.run();
                                notifyChanged.run();
                            }));
                }

                verifyAllTv.setTextColor(!isBusy ? p.tokens.accentText : p.textMuted);
                verifyAllRow.setEnabled(!isBusy);
                verifyAllRow.setClickable(!isBusy);
                verifyAllRow.setAlpha(!isBusy ? 1.0f : 0.55f);

                boolean customized = !isBusy && ProxyScraperConfig.isCustomized(channels);
                resetTv.setTextColor(customized ? p.tokens.dangerRed : p.textMuted);
                resetRow.setEnabled(customized);
                resetRow.setClickable(customized);
                resetRow.setAlpha(customized ? 1.0f : 0.55f);
            };

            clearBtn.setOnClickListener(v -> {
                if (busy.get()) return;
                inputEt.setText("");
                clearStatus.run();
            });

            inputEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override
                public void afterTextChanged(Editable s) {
                    boolean hasText = s != null && s.length() > 0;
                    clearBtn.setVisibility(hasText ? View.VISIBLE : View.GONE);
                    if (!busy.get() && statusTv.getVisibility() == View.VISIBLE) {
                        clearStatus.run();
                    }
                }
            });

            pasteBtn.setOnClickListener(v -> {
                if (busy.get()) return;
                String clip = AndroidHelpers.readClipboardText(activity);
                if (TextUtils.isEmpty(clip)) {
                    sheet.showToast(Translator.get(Keys.ProxyScraperClipboardEmpty));
                    return;
                }
                String extracted = ProxyScraperConfig.extractChannelsForPaste(clip);
                if (TextUtils.isEmpty(extracted)) {
                    sheet.showToast(Translator.get(Keys.ProxyScraperClipboardEmpty));
                    return;
                }
                inputEt.setText(extracted);
                inputEt.setSelection(extracted.length());
                clearStatus.run();
            });

            Runnable submitAdd = () -> {
                if (busy.get()) return;
                AndroidHelpers.hideKeyboard(activity, inputEt);
                String raw = inputEt.getText() != null ? inputEt.getText().toString() : "";
                List<String> parsed = ProxyScraperConfig.parseValidTokens(raw);
                if (parsed.isEmpty()) {
                    showInlineStatus(statusTv, errorColor, Translator.get(Keys.ProxyScraperInvalidChannel));
                    return;
                }

                List<String> existing = ProxyScraperConfig.getChannels();
                int remainingSlots = ProxyScraperConfig.MAX_SOURCE_CHANNELS - existing.size();
                if (remainingSlots <= 0) {
                    String msg = Translator.get(
                            Keys.ProxyScraperSourcesLimit,
                            ProxyScraperConfig.MAX_SOURCE_CHANNELS);
                    showInlineStatus(statusTv, errorColor, msg);
                    return;
                }

                Set<String> existingLower = new HashSet<>();
                for (String ch : existing) {
                    existingLower.add(ch.toLowerCase(Locale.US));
                }
                List<String> toVerify = new ArrayList<>();
                int duplicates = 0;
                for (String cand : parsed) {
                    if (existingLower.contains(cand.toLowerCase(Locale.US))) {
                        duplicates++;
                    } else if (toVerify.size() < remainingSlots) {
                        toVerify.add(cand);
                    }
                }
                if (toVerify.isEmpty()) {
                    String msg = duplicates > 0
                            ? Translator.get(Keys.ProxyScraperChannelExists)
                            : Translator.get(
                                    Keys.ProxyScraperSourcesLimit,
                                    ProxyScraperConfig.MAX_SOURCE_CHANNELS);
                    showInlineStatus(statusTv, errorColor, msg);
                    return;
                }

                busy.set(true);
                addBtn.setText(Translator.get(Keys.ProxyScraperVerifying));
                renderUiHolder[0].run();

                List<String> verifiedNames = new ArrayList<>();
                int[] lastProxyCount = {0};
                List<ProxyScraper.ChannelVerifyResult> failures = new ArrayList<>();

                verifyCandidatesSequentially(
                        toVerify, 0, verifiedNames, lastProxyCount, failures,
                        dismissed, activeHandle,
                        (idx, total, chName) -> {
                            String prog = total > 1
                                    ? Translator.get(Keys.ProxyScraperVerifying)
                                            + " (" + (idx + 1) + "/" + total + ") @" + chName
                                    : Translator.get(Keys.ProxyScraperVerifying) + " @" + chName;
                            showInlineStatus(statusTv, p.tokens.accentText, prog);
                        },
                        () -> {
                            activeHandle[0] = null;
                            if (dismissed.get()) return;
                            busy.set(false);

                            if (!verifiedNames.isEmpty()) {
                                ensureMasterEnabled.run();
                                ProxyScraperConfig.MergeResult merged = ProxyScraperConfig.addVerifiedChannels(verifiedNames);
                                ProxyScraper.refreshActiveInstances();
                                inputEt.setText("");
                                if (failures.isEmpty()) {
                                    clearStatus.run();
                                } else {
                                    showInlineStatus(statusTv, errorColor, formatFailureMessage(failures.get(0)));
                                }
                                notifyChanged.run();

                                String toast;
                                if (verifiedNames.size() == 1 && merged.addedCount == 1) {
                                    toast = Translator.get(
                                            Keys.ProxyScraperChannelAdded,
                                            verifiedNames.get(0),
                                            lastProxyCount[0]);
                                } else {
                                    toast = Translator.get(
                                            Keys.ProxyScraperSourcesSaved,
                                            merged.channels.size());
                                }
                                sheet.showToast(toast);
                            } else {
                                renderUiHolder[0].run();
                                if (!failures.isEmpty()) {
                                    showInlineStatus(statusTv, errorColor, formatFailureMessage(failures.get(0)));
                                } else {
                                    showInlineStatus(statusTv, errorColor, Translator.get(Keys.ProxyScraperVerifyFailed));
                                }
                            }
                        });
            };

            addBtn.setOnClickListener(v -> submitAdd.run());
            inputEt.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submitAdd.run();
                    return true;
                }
                return false;
            });
            ui.bind(composerBox, OPT_ADD_CHANNEL);

            verifyAllRow.setOnClickListener(v -> {
                if (busy.get()) return;
                AndroidHelpers.hideKeyboard(activity, inputEt);
                List<String> current = ProxyScraperConfig.getChannels();
                if (current.isEmpty()) return;

                busy.set(true);
                renderUiHolder[0].run();

                List<String> deadList = new ArrayList<>();
                int[] netErrors = {0};
                verifyAllSequentially(
                        current, 0, deadList, netErrors, dismissed, activeHandle,
                        (idx, total, chName) -> {
                            String prog = Translator.get(Keys.ProxyScraperVerifying)
                                    + " (" + (idx + 1) + "/" + total + ") @" + chName;
                            verifyAllTv.setText(prog);
                            showInlineStatus(statusTv, p.tokens.accentText, prog);
                        },
                        () -> {
                            activeHandle[0] = null;
                            if (dismissed.get()) return;
                            busy.set(false);
                            clearStatus.run();

                            int pruned = 0;
                            if (!deadList.isEmpty()) {
                                ProxyScraperConfig.PruneResult pr = ProxyScraperConfig.pruneChannels(deadList);
                                pruned = pr.removedCount;
                                ProxyScraper.clearChannelCache();
                                ProxyScraper.refreshActiveInstances();
                            }
                            notifyChanged.run();

                            String msg;
                            if (pruned > 0) {
                                msg = Translator.get(Keys.ProxyScraperChannelsPruned, pruned);
                            } else if (!deadList.isEmpty() || netErrors[0] > 0) {
                                msg = Translator.get(Keys.ProxyScraperVerifyFailed);
                            } else {
                                msg = Translator.get(
                                        Keys.ProxyScraperAllValid,
                                        ProxyScraperConfig.getChannels().size());
                            }
                            sheet.showToast(msg);
                        });
            });
            ui.bind(verifyAllRow, OPT_VERIFY_ALL);

            resetRow.setOnClickListener(v -> {
                if (busy.get() || !ProxyScraperConfig.isCustomized()) return;
                String arrow = rtl ? " \u2190 " : " \u2192 ";
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.ProxyScraperSourcesReset))
                        .setMessage(Translator.get(Keys.ProxyScraperSources)
                                + arrow + "@" + ProxyScraperConfig.DEFAULT_CHANNEL_USERNAME)
                        .setPositiveButton(Translator.get(Keys.ProxyScraperSourcesReset), () -> {
                            if (busy.get()) return;
                            ProxyScraperConfig.resetToDefault();
                            ProxyScraper.clearChannelCache();
                            ProxyScraper.refreshActiveInstances();
                            clearStatus.run();
                            notifyChanged.run();
                            String msg = Translator.get(Keys.ProxyScraperSourcesSaved, 1);
                            sheet.showToast(msg);
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
            });
            ui.bind(resetRow, OPT_SOURCES_RESET);
            ui.bind(sourcesCard, OPT_SOURCES);

            masterSwRef[0] = UiSheetComponents.addToggleRow(
                    activity, p, mediumTf, rtl, toggleCard,
                    Translator.get(Keys.ProxyScraper), null,
                    ProxyScraperConfig::isEnabled,
                    ProxyScraperConfig::setEnabled,
                    notifyChanged,
                    false);
            ui.bindMaster(masterSwRef[0]);
            ui.hint(toggleCard, Keys.ProxyScraper + "Desc");

            content.addView(toggleCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams optionsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            optionsLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(optionsCard, optionsLp);

            LinearLayout.LayoutParams sourcesLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sourcesLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(sourcesCard, sourcesLp);

            sheet.dialog.setOnDismissListener(d -> {
                dismissed.set(true);
                AndroidHelpers.hideKeyboard(activity, inputEt);
                if (activeHandle[0] != null) {
                    activeHandle[0].cancel();
                    activeHandle[0] = null;
                }
            });

            renderUiHolder[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    @FunctionalInterface
    private interface ProgressCallback {
        void onStep(int index, int total, String channelName);
    }

    private static void verifyCandidatesSequentially(
            List<String> candidates,
            int index,
            List<String> verifiedNames,
            int[] lastProxyCount,
            List<ProxyScraper.ChannelVerifyResult> failures,
            AtomicBoolean dismissed,
            ProxyScraper.VerifyHandle[] activeHandle,
            ProgressCallback progress,
            Runnable onComplete) {
        if (dismissed.get() || index >= candidates.size()) {
            onComplete.run();
            return;
        }
        String cand = candidates.get(index);
        progress.onStep(index, candidates.size(), cand);
        activeHandle[0] = ProxyScraper.verifyChannel(cand, result -> {
            if (dismissed.get()) return;
            if (result.status == ProxyScraper.VerifyStatus.OK) {
                verifiedNames.add(result.username);
                lastProxyCount[0] = result.proxyCount;
            } else {
                failures.add(result);
            }
            verifyCandidatesSequentially(
                    candidates, index + 1, verifiedNames, lastProxyCount, failures,
                    dismissed, activeHandle, progress, onComplete);
        });
    }

    private static void verifyAllSequentially(
            List<String> channels,
            int index,
            List<String> deadList,
            int[] netErrors,
            AtomicBoolean dismissed,
            ProxyScraper.VerifyHandle[] activeHandle,
            ProgressCallback progress,
            Runnable onComplete) {
        if (dismissed.get() || index >= channels.size()) {
            onComplete.run();
            return;
        }
        String ch = channels.get(index);
        progress.onStep(index, channels.size(), ch);
        activeHandle[0] = ProxyScraper.verifyChannel(ch, result -> {
            if (dismissed.get()) return;
            if (result.status == ProxyScraper.VerifyStatus.NOT_FOUND
                    || result.status == ProxyScraper.VerifyStatus.NO_PROXIES) {
                deadList.add(ch);
            } else if (result.status == ProxyScraper.VerifyStatus.NETWORK_ERROR) {
                netErrors[0]++;
            }
            verifyAllSequentially(channels, index + 1, deadList, netErrors, dismissed, activeHandle, progress, onComplete);
        });
    }

    private static String formatFailureMessage(ProxyScraper.ChannelVerifyResult res) {
        if (res == null) return Translator.get(Keys.ProxyScraperVerifyFailed);
        switch (res.status) {
            case NOT_FOUND:
                return Translator.get(Keys.ProxyScraperChannelNotFound, res.username);
            case NO_PROXIES:
                return Translator.get(Keys.ProxyScraperChannelNoProxies, res.username);
            default:
                return Translator.get(Keys.ProxyScraperVerifyFailed);
        }
    }

    private static void showInlineStatus(TextView tv, int color, String text) {
        tv.setTextColor(color);
        tv.setText(text);
        tv.setVisibility(View.VISIBLE);
    }

    private static View buildChannelRow(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            String username,
            boolean removable,
            Runnable onRemove) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 48));
        row.setPaddingRelative(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, removable ? 6 : 16),
                UiSheetComponents.dp(activity, 8));

        TextView nameTv = new TextView(activity);
        nameTv.setText("@" + username);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!removable) {
            row.addView(nameTv, nameLp);
            return row;
        }

        ImageView removeBtn = new ImageView(activity);
        removeBtn.setImageDrawable(UiVectorIcons.closeIcon(p.textSecondary));
        removeBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int iconPad = UiSheetComponents.dp(activity, 11);
        removeBtn.setPadding(iconPad, iconPad, iconPad, iconPad);
        removeBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 20)));
        removeBtn.setOnClickListener(v -> onRemove.run());

        nameLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
        row.addView(nameTv, nameLp);
        row.addView(removeBtn, btnLp);
        return row;
    }

    private static Runnable buildChipRow(
            UiSheetScope ui,
            LinearLayout parent,
            UiOptionSpec opt,
            String[] titles,
            int[] values,
            UiSheetComponents.IntGetter getter,
            UiSheetComponents.IntSetter setter,
            Runnable onUpdate) {
        Activity activity = ui.activity;
        UiDesign.Palette p = ui.palette;
        Typeface mediumTf = ui.mediumTf;
        boolean rtl = ui.rtl;
        String label = Translator.get(opt.titleKey);
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));

        if (!TextUtils.isEmpty(label)) {
            TextView lblTv = new TextView(activity);
            lblTv.setText(label);
            lblTv.setTextColor(p.textSecondary);
            lblTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            lblTv.setTypeface(mediumTf);
            lblTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            lblTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams lblLp = UiSheetComponents.matchWrap();
            lblLp.bottomMargin = UiSheetComponents.dp(activity, 8);
            section.addView(lblTv, lblLp);
        }

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chipRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);

        final TextView[] chipViews = new TextView[titles.length];
        final float chipRadius = UiSheetComponents.dp(activity, 14);

        for (int i = 0; i < titles.length; i++) {
            final int val = values[i];
            TextView chip = new TextView(activity);
            chip.setText(titles[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTypeface(mediumTf);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setMinimumHeight(UiSheetComponents.dp(activity, 40));
            chip.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 8),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 8));
            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipRadius));
            chip.setClipToOutline(true);
            UiDesign.attachPressScale(chip);

            LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
            if (i > 0) cLp.setMarginStart(UiSheetComponents.dp(activity, 8));
            chipRow.addView(chip, cLp);

            chipViews[i] = chip;
            chip.setOnClickListener(v -> {
                if (getter.get() == val) return;
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                setter.set(val);
                onUpdate.run();
            });
        }

        scroll.addView(chipRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        section.addView(scroll, UiSheetComponents.matchWrap());
        parent.addView(section, UiSheetComponents.matchWrap());
        ui.bind(section, opt);

        final int selectedFg = ContrastGuard.ensureContrast(
                p.tokens.accentText,
                ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                ContrastGuard.MIN_TEXT_CONTRAST);

        return () -> {
            int cur = getter.get();
            for (int i = 0; i < chipViews.length; i++) {
                boolean selected = (values[i] == cur);
                if (selected) {
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(chipRadius);
                    bg.setColor(p.accentSoft);
                    bg.setStroke(
                            Math.max(1, UiSheetComponents.dp(activity, 0.8f)),
                            ContrastGuard.withAlpha(p.accentBlue, 90));
                    chipViews[i].setBackground(bg);
                    chipViews[i].setTextColor(selectedFg);
                } else {
                    chipViews[i].setBackground(UiDesign.createPillDrawable(p, chipRadius));
                    chipViews[i].setTextColor(p.textPrimary);
                }
            }
        };
    }
}
