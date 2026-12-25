package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.chats.ForumTopicsHelper;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.features.messages.deleted.DeletedBadgeRenderer;
import com.magiii.televipnext.features.messages.deleted.DeletedMessagesConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeModifier;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.vault.ui.VaultSheet;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Focused settings bottom sheet for the Show Deleted Messages suite:
 * master &amp; scope switches (Private/Groups/Channels), live bubble preview with composable
 * vector badge components &amp; color swatches, Vault archiving toggles, ignore bots/own,
 * excluded chats picker, and a direct shortcut to the centralized {@link VaultSheet}.
 */
public final class DeletedMessagesSheet {

    private static final UiOptionSpec OPT_PRIVATE =
            UiOptionSpec.of("Private", Keys.ShowDeletedPrivate);
    private static final UiOptionSpec OPT_GROUPS =
            UiOptionSpec.of("Groups", Keys.ShowDeletedGroups);
    private static final UiOptionSpec OPT_CHANNELS =
            UiOptionSpec.of("Channels", Keys.ShowDeletedChannels);
    private static final UiOptionSpec OPT_BADGE_COMPONENTS =
            UiOptionSpec.of("BadgeComponents", Keys.DeletedBadgeComponents);
    private static final UiOptionSpec OPT_BADGE_COLOR =
            UiOptionSpec.of("BadgeColor", Keys.DeletedBadgeColor);
    private static final UiOptionSpec OPT_HIGHLIGHT_BUBBLE =
            UiOptionSpec.of("HighlightBubble", Keys.DeletedHighlightBubble, Keys.DeletedHighlightBubbleDesc);
    private static final UiOptionSpec OPT_IGNORE_BOTS =
            UiOptionSpec.of("IgnoreBots", Keys.DeletedIgnoreBots, Keys.DeletedIgnoreBotsDesc);
    private static final UiOptionSpec OPT_IGNORE_OWN =
            UiOptionSpec.of("IgnoreOwn", Keys.DeletedIgnoreOwn, Keys.DeletedIgnoreOwnDesc);
    private static final UiOptionSpec OPT_EXCLUDED_CHATS =
            UiOptionSpec.of("ExcludedChats", Keys.DeletedExcludedChats, Keys.DeletedExcludedChatsDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.DeletedMessages, UiSheetSpec.TAB_CHATS, Keys.MessagesSettings)
            .keywords("anti-delete deleted vault archive backup json restore media highlight bubble")
            .options(
                    OPT_PRIVATE,
                    OPT_GROUPS,
                    OPT_CHANNELS,
                    OPT_BADGE_COMPONENTS,
                    OPT_BADGE_COLOR,
                    OPT_HIGHLIGHT_BUBBLE,
                    OPT_IGNORE_BOTS,
                    OPT_IGNORE_OWN,
                    OPT_EXCLUDED_CHATS)
            .build();

    private static final int VAULT_BADGE_COLOR = 0xFF7C4DFF;

    private DeletedMessagesSheet() {}

    public static void show(Context ctx, UiDesign.Palette palette, Runnable onChanged) {
        final Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            final UiDesign.Palette p = palette != null ? palette : UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final boolean rtl = Translator.isRtl();
            final int account = UserConfig.getSelectedAccount();
            final AtomicBoolean dismissed = new AtomicBoolean(false);

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.DeletedMessages), null, 0.90f, 760)
                    .setFixedHeight(true);
            final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            final LinearLayout content = sheet.content;
            final Runnable notifyChanged = () -> {
                if (onChanged != null) onChanged.run();
            };

            final LinearLayout[] styleCardHolder = new LinearLayout[1];
            final LinearLayout[] behaviorCardHolder = new LinearLayout[1];
            final LinearLayout[] excludedCardHolder = new LinearLayout[1];

            final Runnable syncDependencyDimming = () -> {
                boolean anyScopeOn = ConfigManager.isShowDeletedAnyEnabled();
                applyCardEnabledState(styleCardHolder[0], anyScopeOn);
                applyCardEnabledState(behaviorCardHolder[0], anyScopeOn);
                applyCardEnabledState(excludedCardHolder[0], anyScopeOn);
            };

            LinearLayout scopeCard = ui.card();
            final ConfigItem[] scopeItems = {
                    ConfigManager.showDeletedPrivate,
                    ConfigManager.showDeletedGroups,
                    ConfigManager.showDeletedChannels
            };
            final UiOptionSpec[] scopeOpts = {
                    OPT_PRIVATE,
                    OPT_GROUPS,
                    OPT_CHANNELS
            };
            final String[] scopeKeys = {
                    Keys.ShowDeletedPrivate,
                    Keys.ShowDeletedGroups,
                    Keys.ShowDeletedChannels
            };
            final UiDesign.PillSwitchView[] scopeSwitches = new UiDesign.PillSwitchView[3];
            final UiDesign.PillSwitchView[] masterSwitchHolder = new UiDesign.PillSwitchView[1];

            final Runnable syncScopeStates = () -> {
                boolean anyOn = false;
                for (int i = 0; i < scopeItems.length; i++) {
                    boolean enabled = scopeItems[i] != null && scopeItems[i].isEnable();
                    if (enabled) anyOn = true;
                    if (scopeSwitches[i] != null) scopeSwitches[i].setChecked(enabled, true);
                }
                if (masterSwitchHolder[0] != null) masterSwitchHolder[0].setChecked(anyOn, true);
                if (anyOn) {
                    ShowDeletedMessages.init();
                }
                syncDependencyDimming.run();
                notifyChanged.run();
            };

            String mDescStr = Translator.getOrDefault(Keys.DeletedMessages + "Desc", "");
            masterSwitchHolder[0] = UiSheetComponents.addToggleRow(
                    activity, p, mediumTf, rtl, scopeCard,
                    Translator.get(Keys.DeletedMessages),
                    TextUtils.isEmpty(mDescStr) ? null : mDescStr,
                    ConfigManager::isShowDeletedAnyEnabled,
                    next -> {
                        for (int i = 0; i < scopeItems.length; i++) {
                            boolean val = next && (i != 2);
                            ConfigPreferences.putBoolean(scopeKeys[i], val);
                            if (scopeItems[i] != null) scopeItems[i].setEnable(val);
                        }
                    },
                    syncScopeStates,
                    false);
            ui.bindMaster(masterSwitchHolder[0]);

            for (int i = 0; i < scopeKeys.length; i++) {
                scopeCard.addView(UiSheetComponents.createDivider(activity, p));
                final int idx = i;
                LinearLayout sRow = new LinearLayout(activity);
                sRow.setOrientation(LinearLayout.HORIZONTAL);
                sRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                sRow.setGravity(Gravity.CENTER_VERTICAL);
                sRow.setMinimumHeight(UiSheetComponents.dp(activity, 50));
                sRow.setPaddingRelative(
                        UiSheetComponents.dp(activity, 24),
                        UiSheetComponents.dp(activity, 11),
                        UiSheetComponents.dp(activity, 16),
                        UiSheetComponents.dp(activity, 11));
                sRow.setBackground(UiDesign.createRowRipple(p.ripple));

                TextView sTitle = new TextView(activity);
                sTitle.setText(Translator.get(scopeKeys[idx]));
                sTitle.setTextColor(p.textPrimary);
                sTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                sTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                sTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

                boolean initOn = scopeItems[idx] != null && scopeItems[idx].isEnable();
                UiDesign.PillSwitchView sSw = new UiDesign.PillSwitchView(activity, initOn, p);
                scopeSwitches[idx] = sSw;

                LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                stLp.setMarginEnd(UiSheetComponents.dp(activity, 12));
                LinearLayout.LayoutParams sSwLp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
                sRow.addView(sTitle, stLp);
                sRow.addView(sSw, sSwLp);

                Runnable toggleScope = () -> {
                    boolean cur = scopeItems[idx] != null && scopeItems[idx].isEnable();
                    boolean next = !cur;
                    ConfigPreferences.putBoolean(scopeKeys[idx], next);
                    if (scopeItems[idx] != null) scopeItems[idx].setEnable(next);
                    sSw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    syncScopeStates.run();
                };
                sRow.setOnClickListener(v -> toggleScope.run());
                sSw.setOnClickListener(v -> toggleScope.run());
                scopeCard.addView(sRow, UiSheetComponents.matchWrap());
                ui.bind(sRow, scopeOpts[idx]);
            }
            content.addView(scopeCard, UiSheetComponents.matchWrap());

            LinearLayout styleCard = ui.card();
            styleCardHolder[0] = styleCard;

            LinearLayout styleBody = new LinearLayout(activity);
            styleBody.setOrientation(LinearLayout.VERTICAL);
            styleBody.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 14));

            styleBody.addView(createSectionCaption(activity, p, mediumTf, rtl,
                    Translator.get(Keys.DeletedBadgePreview)), UiSheetComponents.matchWrap());

            LinearLayout bubble = new LinearLayout(activity);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding(
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 8));
            final float bubbleRadius = UiSheetComponents.dp(activity, 14);
            bubble.setBackground(UiDesign.createInsetSurfaceDrawable(p, bubbleRadius));

            TextView sampleText = new TextView(activity);
            sampleText.setText(Translator.get(Keys.CopyAttrSampleMessage));
            sampleText.setTextColor(p.textPrimary);
            sampleText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            sampleText.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            sampleText.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            bubble.addView(sampleText, UiSheetComponents.matchWrap());

            final TextView previewTimeTv = new TextView(activity);
            previewTimeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            previewTimeTv.setTypeface(mediumTf);
            previewTimeTv.setGravity(Gravity.END);
            bubble.addView(previewTimeTv, UiSheetComponents.topMarginLp(activity, 4));
            styleBody.addView(bubble, UiSheetComponents.topMarginLp(activity, 8));

            TextView partsLbl = createSectionCaption(activity, p, mediumTf, rtl,
                    Translator.get(Keys.DeletedBadgeComponents));
            styleBody.addView(partsLbl, UiSheetComponents.topMarginLp(activity, 14));

            final LinearLayout partsList = new LinearLayout(activity);
            partsList.setOrientation(LinearLayout.VERTICAL);
            partsList.setBackground(UiDesign.createInsetSurfaceDrawable(p, UiSheetComponents.dp(activity, 14)));
            partsList.setClipToOutline(true);
            styleBody.addView(partsList, UiSheetComponents.topMarginLp(activity, 8));

            TextView colorLbl = createSectionCaption(activity, p, mediumTf, rtl,
                    Translator.get(Keys.DeletedBadgeColor));
            styleBody.addView(colorLbl, UiSheetComponents.topMarginLp(activity, 14));

            final LinearLayout colorRow = new LinearLayout(activity);
            colorRow.setOrientation(LinearLayout.HORIZONTAL);
            colorRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            colorRow.setGravity(Gravity.CENTER_VERTICAL);
            styleBody.addView(colorRow, UiSheetComponents.topMarginLp(activity, 8));

            final long sampleDeletedAt = System.currentTimeMillis();
            final String sampleTimeHhmm = new SimpleDateFormat("HH:mm", Translator.getCurrentLocale())
                    .format(new Date(sampleDeletedAt));
            final String deletedWord = Translator.get(Keys.Deleted);

            final int[] partBits = {
                    DeletedMessagesConfig.PART_ICON,
                    DeletedMessagesConfig.PART_TEXT,
                    DeletedMessagesConfig.PART_TIME
            };
            final String[] partKeys = {
                    Keys.DeletedPartIcon,
                    Keys.DeletedPartText,
                    Keys.DeletedPartTime
            };
            final String[] partLabels = {
                    Translator.get(Keys.DeletedPartIcon),
                    Translator.get(Keys.DeletedPartText),
                    Translator.get(Keys.DeletedPartTime)
            };
            final UiDesign.PillSwitchView[] partSwitches = new UiDesign.PillSwitchView[3];
            final TextView[] partPreviewPills = new TextView[3];
            final Runnable[] renderBadgeControls = new Runnable[1];

            for (int i = 0; i < partBits.length; i++) {
                if (i > 0) partsList.addView(UiSheetComponents.createDivider(activity, p));
                final int idx = i;
                final int bit = partBits[i];

                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(UiSheetComponents.dp(activity, 50));
                row.setPadding(
                        UiSheetComponents.dp(activity, 14),
                        UiSheetComponents.dp(activity, 10),
                        UiSheetComponents.dp(activity, 14),
                        UiSheetComponents.dp(activity, 10));
                row.setBackground(UiDesign.createRowRipple(p.ripple));

                TextView miniPill = new TextView(activity);
                miniPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                miniPill.setTypeface(mediumTf);
                miniPill.setSingleLine(true);
                miniPill.setEllipsize(TextUtils.TruncateAt.END);
                miniPill.setMaxWidth(UiSheetComponents.dp(activity, 96));
                miniPill.setGravity(Gravity.CENTER);
                miniPill.setMinWidth(UiSheetComponents.dp(activity, 58));
                miniPill.setMinHeight(UiSheetComponents.dp(activity, 26));
                miniPill.setPadding(
                        UiSheetComponents.dp(activity, 8),
                        UiSheetComponents.dp(activity, 4),
                        UiSheetComponents.dp(activity, 8),
                        UiSheetComponents.dp(activity, 4));
                miniPill.setBackground(UiDesign.createPillDrawable(p, UiSheetComponents.dp(activity, 8)));
                partPreviewPills[idx] = miniPill;

                TextView titleTv = new TextView(activity);
                titleTv.setText(partLabels[idx]);
                titleTv.setTextColor(p.textPrimary);
                titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                titleTv.setTypeface(mediumTf);
                titleTv.setSingleLine(true);
                titleTv.setEllipsize(TextUtils.TruncateAt.END);
                titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

                UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(
                        activity, DeletedMessagesConfig.isBadgePartEnabled(bit), p);
                partSwitches[idx] = sw;

                LinearLayout.LayoutParams mpLp = UiSheetComponents.wrapWrap();
                mpLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                tLp.setMarginEnd(UiSheetComponents.dp(activity, 12));
                LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
                row.addView(miniPill, mpLp);
                row.addView(titleTv, tLp);
                row.addView(sw, swLp);

                Runnable togglePart = () -> {
                    boolean currentlyOn = DeletedMessagesConfig.isBadgePartEnabled(bit);
                    boolean changed = DeletedMessagesConfig.setBadgePartEnabled(bit, !currentlyOn);
                    if (!changed) {
                        row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        return;
                    }
                    sw.setChecked(!currentlyOn, true);
                    sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    MessageTimeModifier.refreshAllVisibleDeletedCells();
                    if (renderBadgeControls[0] != null) renderBadgeControls[0].run();
                };
                row.setOnClickListener(v -> togglePart.run());
                sw.setOnClickListener(v -> togglePart.run());
                partsList.addView(row, UiSheetComponents.matchWrap());
                ui.bind(row, partKeys[idx]);
            }
            ui.bind(partsList, OPT_BADGE_COMPONENTS);

            renderBadgeControls[0] = () -> {
                int curParts = DeletedMessagesConfig.getBadgeParts();
                int curColorIdx = DeletedMessagesConfig.getColorPreset();
                int curColor = DeletedMessagesConfig.resolveBadgeColor(curColorIdx);
                boolean highlightOn = DeletedMessagesConfig.isHighlightBubble();

                final int effBubbleBg;
                if (highlightOn) {
                    int tintFill = ContrastGuard.withAlpha(curColor, p.light ? 26 : 38);
                    GradientDrawable hlBg = new GradientDrawable();
                    hlBg.setCornerRadius(bubbleRadius);
                    hlBg.setColor(tintFill);
                    hlBg.setStroke(
                            Math.max(1, UiSheetComponents.dp(activity, 1.3f)),
                            ContrastGuard.withAlpha(curColor, p.light ? 98 : 122));
                    bubble.setBackground(hlBg);
                    effBubbleBg = ContrastGuard.compositeOver(tintFill, p.cardFillTop);
                } else {
                    bubble.setBackground(UiDesign.createInsetSurfaceDrawable(p, bubbleRadius));
                    effBubbleBg = p.usesFloatingChrome
                            ? ContrastGuard.compositeOver(p.pillFillTop, p.cardFillTop)
                            : p.baseBg;
                }

                int readableBubbleColor = ContrastGuard.ensureContrast(
                        curColor, effBubbleBg, ContrastGuard.MIN_TEXT_CONTRAST);
                SpannableStringBuilder previewSsb = DeletedBadgeRenderer.buildBadgeSpannable(
                        deletedWord, curParts, sampleDeletedAt, readableBubbleColor);
                int timeStart = previewSsb.length();
                previewSsb.append("  14:32");
                previewSsb.setSpan(new ForegroundColorSpan(p.textSecondary),
                        timeStart, previewSsb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                previewTimeTv.setText(previewSsb);

                int effPillBg = ContrastGuard.compositeOver(p.pillFillTop, p.cardFillTop);
                int readablePillColor = ContrastGuard.ensureContrast(
                        curColor, effPillBg, ContrastGuard.MIN_TEXT_CONTRAST);

                boolean singleActive = Integer.bitCount(curParts) <= 1;
                for (int i = 0; i < partBits.length; i++) {
                    boolean on = DeletedMessagesConfig.hasBadgePart(curParts, partBits[i]);
                    partSwitches[i].setChecked(on, false);
                    partSwitches[i].setAlpha(on && singleActive ? 0.65f : 1f);

                    int pillColor = on ? readablePillColor : p.textMuted;
                    if (partBits[i] == DeletedMessagesConfig.PART_ICON) {
                        partPreviewPills[i].setText(DeletedBadgeRenderer.buildBadgeSpannable(
                                deletedWord, DeletedMessagesConfig.PART_ICON, sampleDeletedAt, pillColor));
                    } else if (partBits[i] == DeletedMessagesConfig.PART_TEXT) {
                        partPreviewPills[i].setText(deletedWord);
                        partPreviewPills[i].setTextColor(pillColor);
                    } else {
                        partPreviewPills[i].setText(sampleTimeHhmm);
                        partPreviewPills[i].setTextColor(pillColor);
                    }
                }

                colorRow.removeAllViews();
                for (int i = 0; i < DeletedMessagesConfig.COLOR_PRESETS.length; i++) {
                    final int idx = i;
                    int swatchColor = DeletedMessagesConfig.COLOR_PRESETS[i];
                    boolean selected = (idx == curColorIdx);
                    View swatch = createColorSwatch(activity, swatchColor, selected, () -> {
                        DeletedMessagesConfig.setColorPreset(idx);
                        MessageTimeModifier.refreshAllVisibleDeletedCells();
                        renderBadgeControls[0].run();
                    });
                    LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                            UiSheetComponents.dp(activity, 40), UiSheetComponents.dp(activity, 40));
                    dLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
                    colorRow.addView(swatch, dLp);
                }
                ui.bind(colorRow, OPT_BADGE_COLOR);
                if (styleCardHolder[0] != null) {
                    UiSheetComponents.setGroupInteractive(colorRow, ConfigManager.isShowDeletedAnyEnabled());
                }
            };
            renderBadgeControls[0].run();

            styleCard.addView(styleBody, UiSheetComponents.matchWrap());
            ui.toggle(
                    styleCard,
                    OPT_HIGHLIGHT_BUBBLE,
                    DeletedMessagesConfig::isHighlightBubble,
                    DeletedMessagesConfig::setHighlightBubble,
                    () -> {
                        renderBadgeControls[0].run();
                        MessageTimeModifier.refreshAllVisibleDeletedCells();
                    });
            content.addView(styleCard, UiSheetComponents.topMarginLp(activity, 12));

            LinearLayout behaviorCard = ui.card();
            behaviorCardHolder[0] = behaviorCard;

            ui.toggle(
                    behaviorCard,
                    OPT_IGNORE_BOTS,
                    DeletedMessagesConfig::isIgnoreBots,
                    DeletedMessagesConfig::setIgnoreBots,
                    null,
                    false);

            ui.toggle(
                    behaviorCard,
                    OPT_IGNORE_OWN,
                    DeletedMessagesConfig::isIgnoreOwnMessages,
                    DeletedMessagesConfig::setIgnoreOwnMessages,
                    null);
            content.addView(behaviorCard, UiSheetComponents.topMarginLp(activity, 12));

            LinearLayout excludedCard = ui.card();
            excludedCardHolder[0] = excludedCard;
            excludedCard.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 14),
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 14));

            LinearLayout exHeader = new LinearLayout(activity);
            exHeader.setOrientation(LinearLayout.HORIZONTAL);
            exHeader.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            exHeader.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout exTitles = new LinearLayout(activity);
            exTitles.setOrientation(LinearLayout.VERTICAL);
            final TextView exTitle = new TextView(activity);
            exTitle.setTextColor(p.textPrimary);
            exTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            exTitle.setTypeface(mediumTf);
            exTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            exTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            exTitles.addView(exTitle, UiSheetComponents.matchWrap());

            final TextView exDesc = new TextView(activity);
            exDesc.setTextColor(p.textSecondary);
            exDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            exDesc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            exDesc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            exTitles.addView(exDesc, UiSheetComponents.topMarginLp(activity, 2));
            exHeader.addView(exTitles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            excludedCard.addView(exHeader, UiSheetComponents.matchWrap());

            final int accentPillFg = ContrastGuard.ensureContrast(
                    p.tokens.accentText,
                    ContrastGuard.compositeOver(p.accentSoft, p.cardFillTop),
                    ContrastGuard.MIN_TEXT_CONTRAST);

            LinearLayout modeRow = new LinearLayout(activity);
            modeRow.setOrientation(LinearLayout.HORIZONTAL);
            modeRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            modeRow.setGravity(Gravity.CENTER_VERTICAL);
            final TextView excludeModeBtn = createMiniActionPill(activity, p, mediumTf,
                    Translator.get(Keys.DeletedFilterModeExclude), p.textSecondary, Color.TRANSPARENT);
            final TextView allowlistModeBtn = createMiniActionPill(activity, p, mediumTf,
                    Translator.get(Keys.DeletedFilterModeAllowlist), p.textSecondary, Color.TRANSPARENT);
            LinearLayout.LayoutParams modeBtn1Lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            modeBtn1Lp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            LinearLayout.LayoutParams modeBtn2Lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            modeRow.addView(excludeModeBtn, modeBtn1Lp);
            modeRow.addView(allowlistModeBtn, modeBtn2Lp);
            excludedCard.addView(modeRow, UiSheetComponents.topMarginLp(activity, 10));

            LinearLayout filterActionsRow = new LinearLayout(activity);
            filterActionsRow.setOrientation(LinearLayout.HORIZONTAL);
            filterActionsRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            filterActionsRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView addExBtn = createMiniActionPill(activity, p, mediumTf,
                    Translator.get(Keys.DeletedAddExcludedChat), accentPillFg, p.accentSoft);
            TextView addTopicBtn = createMiniActionPill(activity, p, mediumTf,
                    Translator.get(Keys.DeletedAddTopic), accentPillFg, p.accentSoft);
            LinearLayout.LayoutParams addChatLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            addChatLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            LinearLayout.LayoutParams addTopicLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            filterActionsRow.addView(addExBtn, addChatLp);
            filterActionsRow.addView(addTopicBtn, addTopicLp);
            excludedCard.addView(filterActionsRow, UiSheetComponents.topMarginLp(activity, 8));

            final UiWrapFlowLayout excludedChips = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
            excludedCard.addView(excludedChips, UiSheetComponents.topMarginLp(activity, 10));

            final Runnable[] renderExcluded = new Runnable[1];
            renderExcluded[0] = () -> {
                boolean allowMode = DeletedMessagesConfig.isAllowlistMode();
                exTitle.setText(Translator.get(allowMode
                        ? Keys.DeletedChatFilterTitle : Keys.DeletedExcludedChats));
                exDesc.setText(Translator.get(allowMode
                        ? Keys.DeletedAllowlistDesc : Keys.DeletedExcludedChatsDesc));
                addExBtn.setText(Translator.get(allowMode
                        ? Keys.DeletedAddAllowedChat : Keys.DeletedAddExcludedChat));
                styleModePill(activity, p, excludeModeBtn, !allowMode, accentPillFg);
                styleModePill(activity, p, allowlistModeBtn, allowMode, accentPillFg);

                excludedChips.removeAllViews();
                Map<String, String> map = DeletedMessagesConfig.getActiveTargets();
                Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(UserConfig.getSelectedAccount());
                int visibleCount = 0;
                for (Map.Entry<String, String> e : map.entrySet()) {
                    final String targetKey = e.getKey();
                    final long did = DeletedMessagesConfig.parseTargetDialogId(targetKey);
                    if (did == 0L || concealed.contains(did)) continue;
                    visibleCount++;
                    View chip = buildExcludedChatChip(activity, p, mediumTf, rtl, e.getValue(), () -> {
                        DeletedMessagesConfig.removeActiveTarget(targetKey);
                        renderExcluded[0].run();
                    });
                    excludedChips.addView(chip, UiSheetComponents.wrapWrap());
                }
                if (visibleCount == 0) {
                    TextView none = new TextView(activity);
                    none.setText(Translator.get(allowMode
                            ? Keys.DeletedNoAllowedChats : Keys.DeletedNoExcludedChats));
                    none.setTextColor(p.textMuted);
                    none.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                    excludedChips.addView(none, UiSheetComponents.wrapWrap());
                }
                UiSheetComponents.setGroupInteractive(excludedChips, ConfigManager.isShowDeletedAnyEnabled());
            };
            renderExcluded[0].run();

            excludeModeBtn.setOnClickListener(v -> {
                if (DeletedMessagesConfig.isAllowlistMode()) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    DeletedMessagesConfig.setFilterMode(DeletedMessagesConfig.FILTER_MODE_EXCLUDE);
                    renderExcluded[0].run();
                }
            });
            allowlistModeBtn.setOnClickListener(v -> {
                if (!DeletedMessagesConfig.isAllowlistMode()) {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    DeletedMessagesConfig.setFilterMode(DeletedMessagesConfig.FILTER_MODE_ALLOWLIST);
                    renderExcluded[0].run();
                }
            });
            addExBtn.setOnClickListener(v -> openExcludeChatPicker(
                    activity, sheet, p, mediumTf, rtl, renderExcluded[0]));
            addTopicBtn.setOnClickListener(v -> openTopicFilterFlow(
                    activity, sheet, p, mediumTf, rtl, account, renderExcluded[0]));
            ui.bind(excludedCard, OPT_EXCLUDED_CHATS);
            content.addView(excludedCard, UiSheetComponents.topMarginLp(activity, 12));

            LinearLayout vaultCard = ui.card();
            vaultCard.setOrientation(LinearLayout.HORIZONTAL);
            vaultCard.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            vaultCard.setGravity(Gravity.CENTER_VERTICAL);
            vaultCard.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 13),
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 13));
            vaultCard.setForeground(UiDesign.createPillRippleOverlay(
                    p.ripple, UiSheetComponents.dp(activity, p.cardRadiusDp)));

            ImageView vIcon = new ImageView(activity);
            vIcon.setImageDrawable(UiDesign.badgeDrawable(
                    p, VAULT_BADGE_COLOR, UiSheetComponents.dp(activity, 9), UiVectorIcons.ICON_VAULT, Color.WHITE));
            LinearLayout.LayoutParams vIconLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 34), UiSheetComponents.dp(activity, 34));
            vIconLp.setMarginEnd(UiSheetComponents.dp(activity, 12));

            LinearLayout vTextCol = new LinearLayout(activity);
            vTextCol.setOrientation(LinearLayout.VERTICAL);
            TextView vTitle = new TextView(activity);
            vTitle.setText(Translator.get(Keys.Vault));
            vTitle.setTextColor(p.textPrimary);
            vTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            vTitle.setTypeface(mediumTf);
            vTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            vTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            vTextCol.addView(vTitle, UiSheetComponents.matchWrap());

            final TextView vSub = new TextView(activity);
            vSub.setText(Translator.get(Keys.VaultDesc));
            vSub.setTextColor(p.textSecondary);
            vSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            vSub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            vSub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            vTextCol.addView(vSub, UiSheetComponents.topMarginLp(activity, 2));

            TextView openPill = createMiniActionPill(activity, p, mediumTf,
                    Translator.get(Keys.VaultOpenBtn), accentPillFg, p.accentSoft);
            LinearLayout.LayoutParams vtLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams opLp = UiSheetComponents.wrapWrap();
            opLp.setMarginStart(UiSheetComponents.dp(activity, 10));
            vaultCard.addView(vIcon, vIconLp);
            vaultCard.addView(vTextCol, vtLp);
            vaultCard.addView(openPill, opLp);

            final Runnable loadVaultSub = () -> ModuleStorage.getStorage().post(() -> {
                VaultDatabase db = VaultDatabase.getInstance();
                if (db == null) return;
                final VaultModels.VaultStats st = db.getStats(account, HiddenChatsSession.getConcealedDialogs(account));
                MainThread.post(() -> {
                    if (dismissed.get() || activity.isFinishing()) return;
                    if (st.totalItems() > 0) {
                        vSub.setText(Translator.get(
                                Keys.VaultCardSummaryFormat,
                                st.deletedCount, st.editedMessageCount, VaultSheet.formatSize(st.totalBytes())));
                    } else {
                        vSub.setText(Translator.get(Keys.VaultDesc));
                    }
                });
            });
            loadVaultSub.run();

            vaultCard.setOnClickListener(v -> VaultSheet.show(activity, p, () -> {
                loadVaultSub.run();
                renderExcluded[0].run();
                notifyChanged.run();
            }));
            ui.bind(vaultCard, Keys.Vault);
            content.addView(vaultCard, UiSheetComponents.topMarginLp(activity, 12));

            syncDependencyDimming.run();

            sheet.dialog.setOnDismissListener(d -> dismissed.set(true));
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void applyCardEnabledState(View card, boolean enabled) {
        if (card == null) return;
        card.setAlpha(enabled ? 1f : 0.45f);
        UiSheetComponents.setGroupInteractive(card, enabled);
    }

    private static View buildExcludedChatChip(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String label,
            Runnable onRemove) {
        LinearLayout chip = new LinearLayout(activity);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        chip.setPaddingRelative(
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 8));
        float radius = UiSheetComponents.dp(activity, 14);
        chip.setBackground(UiDesign.createPillDrawable(p, radius));
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        chip.setClipToOutline(true);
        UiDesign.attachPressScale(chip);

        TextView nameTv = new TextView(activity);
        nameTv.setText(label);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        nameTv.setTypeface(mediumTf);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameTv.setMaxWidth(UiSheetComponents.dp(activity, 200));

        TextView closeTv = new TextView(activity);
        closeTv.setText("\u00D7");
        closeTv.setTextColor(p.textSecondary);
        closeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        closeTv.setTypeface(mediumTf);
        LinearLayout.LayoutParams xLp = UiSheetComponents.wrapWrap();
        xLp.setMarginStart(UiSheetComponents.dp(activity, 6));

        chip.addView(nameTv, UiSheetComponents.wrapWrap());
        chip.addView(closeTv, xLp);
        chip.setOnClickListener(v -> onRemove.run());
        return chip;
    }

    private static void styleModePill(
            Activity activity,
            UiDesign.Palette p,
            TextView pill,
            boolean selected,
            int accentFg) {
        float radius = UiSheetComponents.dp(activity, 12);
        if (selected) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(p.accentSoft);
            bg.setCornerRadius(radius);
            pill.setBackground(bg);
            pill.setTextColor(accentFg);
        } else {
            pill.setBackground(UiDesign.createPillDrawable(p, radius));
            pill.setTextColor(p.textSecondary);
        }
    }

    private static void openExcludeChatPicker(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            Runnable onUpdated) {
        String title = Translator.get(DeletedMessagesConfig.isAllowlistMode()
                ? Keys.DeletedChatFilterTitle : Keys.DeletedExcludedChats);
        UiChatPickerPage.open(
                activity,
                sheet,
                p,
                mediumTf,
                rtl,
                title,
                new UiChatPickerPage.SelectionAdapter() {
                    @Override
                    public Map<Long, String> getSelectedSnapshot() {
                        return DeletedMessagesConfig.getActiveWholeDialogs();
                    }

                    @Override
                    public boolean isSelected(long dialogId) {
                        return DeletedMessagesConfig.isWholeDialogInActiveList(dialogId);
                    }

                    @Override
                    public void setSelected(long dialogId, String chatTitle, boolean selected) {
                        if (selected) {
                            DeletedMessagesConfig.addActiveTarget(dialogId, 0L, chatTitle);
                        } else {
                            DeletedMessagesConfig.removeActiveTarget(String.valueOf(dialogId));
                        }
                    }
                },
                onUpdated);
    }

    private static void openTopicFilterFlow(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int account,
            Runnable onUpdated) {
        final Map<Long, String> chosen = new LinkedHashMap<>();
        final long[] tappedId = {0L};
        final String[] tappedTitle = {""};
        final boolean[] handled = {false};
        UiChatPickerPage.open(
                activity,
                sheet,
                p,
                mediumTf,
                rtl,
                Translator.get(Keys.DeletedPickForumGroup),
                new UiChatPickerPage.SelectionAdapter() {
                    @Override
                    public Map<Long, String> getSelectedSnapshot() {
                        return new LinkedHashMap<>(chosen);
                    }

                    @Override
                    public boolean isSelected(long dialogId) {
                        return chosen.containsKey(dialogId);
                    }

                    @Override
                    public void setSelected(long dialogId, String chatTitle, boolean selected) {
                        if (handled[0]) return;
                        chosen.clear();
                        if (selected && dialogId != 0L) {
                            String clean = chatTitle != null && !chatTitle.trim().isEmpty()
                                    ? chatTitle.trim() : UiChatPickerPage.resolveChatDisplayName(dialogId, null);
                            chosen.put(dialogId, clean);
                            tappedId[0] = dialogId;
                            tappedTitle[0] = clean;
                        }
                    }
                },
                () -> {
                    if (handled[0] || tappedId[0] == 0L) return;
                    handled[0] = true;
                    final long did = tappedId[0];
                    final String chatTitle = tappedTitle[0];
                    Runnable openTopics = () -> {
                        if (did >= 0L) {
                            sheet.showToast(Translator.get(Keys.DeletedPickForumGroup), true);
                            return;
                        }
                        ForumTopicPickerPage.openMultiSelect(
                                activity,
                                sheet,
                                p,
                                mediumTf,
                                rtl,
                                account,
                                did,
                                chatTitle,
                                new ForumTopicPickerPage.MultiSelectAdapter() {
                                    @Override
                                    public boolean isSelected(long topicId) {
                                        return DeletedMessagesConfig.isTopicInActiveList(did, topicId);
                                    }

                                    @Override
                                    public void setSelected(long topicId, String topicTitle, boolean selected) {
                                        if (selected) {
                                            DeletedMessagesConfig.addActiveTarget(
                                                    did,
                                                    topicId,
                                                    ForumTopicsHelper.formatChatTopicLabel(chatTitle, topicTitle, topicId));
                                        } else {
                                            DeletedMessagesConfig.removeActiveTarget(
                                                    DeletedMessagesConfig.targetKey(did, topicId));
                                        }
                                    }
                                },
                                onUpdated);
                    };
                    if (!sheet.popPageThen(openTopics)) {
                        sheet.content.postDelayed(() -> {
                            if (!activity.isFinishing() && sheet.dialog.isShowing()) {
                                sheet.popPageThen(openTopics);
                            }
                        }, 280L);
                    }
                });
    }

    private static View createColorSwatch(
            Activity activity,
            int swatchColor,
            boolean selected,
            Runnable onClick) {
        FrameLayout wrap = new FrameLayout(activity);
        if (selected) {
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.TRANSPARENT);
            ring.setStroke(UiSheetComponents.dp(activity, 2f), swatchColor);
            wrap.setBackground(ring);
        }
        View dot = new ColorDotView(activity, swatchColor, selected);
        FrameLayout.LayoutParams dotLp = new FrameLayout.LayoutParams(
                UiSheetComponents.dp(activity, 30), UiSheetComponents.dp(activity, 30), Gravity.CENTER);
        wrap.addView(dot, dotLp);
        UiDesign.attachPressScale(wrap);
        wrap.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onClick.run();
        });
        return wrap;
    }

    private static final class ColorDotView extends View {
        private final int fillColor;
        private final boolean checked;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path checkPath = new Path();

        ColorDotView(Context ctx, int fillColor, boolean checked) {
            super(ctx);
            this.fillColor = fillColor;
            this.checked = checked;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float r = Math.min(w, h) * 0.5f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fillColor);
            canvas.drawCircle(w * 0.5f, h * 0.5f, r, paint);
            if (checked) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(ContrastGuard.bestOnColor(fillColor));
                paint.setStrokeWidth(Math.max(2f, w * 0.095f));
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                checkPath.reset();
                checkPath.moveTo(w * 0.28f, h * 0.52f);
                checkPath.lineTo(w * 0.44f, h * 0.67f);
                checkPath.lineTo(w * 0.73f, h * 0.35f);
                canvas.drawPath(checkPath, paint);
            }
        }
    }

    private static TextView createMiniActionPill(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            String text,
            int textColor,
            int bgColor) {
        TextView btn = new TextView(activity);
        btn.setText(text);
        btn.setTextColor(textColor);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btn.setTypeface(mediumTf);
        btn.setGravity(Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        btn.setPadding(
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 8),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(UiSheetComponents.dp(activity, 12));
        btn.setBackground(bg);
        btn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, UiSheetComponents.dp(activity, 12)));
        UiDesign.attachPressScale(btn);
        return btn;
    }

    private static TextView createSectionCaption(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String text) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(mediumTf);
        tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        return tv;
    }
}
