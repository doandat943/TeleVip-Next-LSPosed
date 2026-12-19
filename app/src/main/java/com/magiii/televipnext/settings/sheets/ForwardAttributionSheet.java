package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.QuoteSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.forward.ForwardAttributionConfig;
import com.magiii.televipnext.features.messages.forward.ForwardAttributionFormatter;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Customization bottom sheet for "Say where a copy came from"
 * featuring a live message-bubble preview, a master enable switch, per-field
 * content switches, and style/layout chips.
 */
public final class ForwardAttributionSheet {

    private static final UiOptionSpec OPT_DEFAULT_MODE = UiOptionSpec.of("DefaultMode", Keys.CopyAttrDefaultMode);
    private static final UiOptionSpec OPT_SERVER_FAST_FORWARD = UiOptionSpec.of(
            "ServerFastForward", Keys.CopyAttrServerFastForward, Keys.CopyAttrServerFastForwardDesc);
    private static final UiOptionSpec OPT_HIDE_SENDER = UiOptionSpec.of(
            "HideSender", Keys.CopyAttrHideSender, Keys.CopyAttrHideSenderDesc);
    private static final UiOptionSpec OPT_SENDER = UiOptionSpec.of("Sender", Keys.CopyAttrSender);
    private static final UiOptionSpec OPT_CHAT = UiOptionSpec.of("Chat", Keys.CopyAttrChat);
    private static final UiOptionSpec OPT_MESSAGE_ID = UiOptionSpec.of("MessageId", Keys.CopyAttrMessageId);
    private static final UiOptionSpec OPT_DATE = UiOptionSpec.of("Date", Keys.CopyAttrDate);
    private static final UiOptionSpec OPT_TIME = UiOptionSpec.of("Time", Keys.CopyAttrTime);
    private static final UiOptionSpec OPT_LINKS = UiOptionSpec.of("Links", Keys.CopyAttrLinks);
    private static final UiOptionSpec OPT_PREFIX = UiOptionSpec.of("Prefix", Keys.CopyAttrPrefix);
    private static final UiOptionSpec OPT_STYLE = UiOptionSpec.of("Style", Keys.CopyAttrStyle);
    private static final UiOptionSpec OPT_POSITION = UiOptionSpec.of("Position", Keys.CopyAttrPosition);
    private static final UiOptionSpec OPT_SPACING = UiOptionSpec.of("Spacing", Keys.CopyAttrSpacing);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.ForwardAttribution, UiSheetSpec.TAB_CHATS, Keys.SendingInteractionSettings)
            .keywords("attribution forward source sender hide drop author header footer quote italic bold hls video quality album fast edit")
            .options(
                    OPT_DEFAULT_MODE,
                    OPT_SERVER_FAST_FORWARD,
                    OPT_HIDE_SENDER,
                    OPT_SENDER,
                    OPT_CHAT,
                    OPT_MESSAGE_ID,
                    OPT_DATE,
                    OPT_TIME,
                    OPT_LINKS,
                    OPT_PREFIX,
                    OPT_STYLE,
                    OPT_POSITION,
                    OPT_SPACING)
            .build();

    private ForwardAttributionSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ForwardAttribution), 0.88f, 740);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);

            LinearLayout content = sheet.content;

            TextView previewText = new TextView(activity);
            previewText.setTextColor(p.textPrimary);
            previewText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            previewText.setLineSpacing(UiSheetComponents.dp(activity, 3), 1.0f);
            previewText.setGravity(Gravity.LEFT);
            previewText.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);

            LinearLayout previewCard = ui.card();
            ui.sectionHeader(previewCard, Keys.CopyAttrPreview,
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MESSAGES);
            previewCard.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout bubble = new LinearLayout(activity);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12));
            GradientDrawable bubbleBg = new GradientDrawable();
            bubbleBg.setCornerRadius(UiSheetComponents.dp(activity, p.usesFloatingChrome ? 18 : 14));
            bubbleBg.setColor(Color.argb(p.light ? 24 : 38,
                    Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)));
            bubbleBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.8f)),
                    Color.argb(p.light ? 44 : 62,
                            Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)));
            bubble.setBackground(bubbleBg);
            bubble.addView(previewText, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams bubbleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bubbleLp.setMargins(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 14));
            previewCard.addView(bubble, bubbleLp);
            content.addView(previewCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final LinearLayout contentCard = ui.card();
            final LinearLayout styleCard = ui.card();
            final List<Runnable> syncTasks = new ArrayList<>();

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable renderUi = () -> {
                for (Runnable r : syncTasks) {
                    r.run();
                }
                ForwardAttributionFormatter.Config cfg = ForwardAttributionConfig.load();
                ui.applyEnabledAlpha(cfg.enabled, contentCard, styleCard);
                renderPreview(activity, p, previewText, cfg);
            };
            Runnable refreshAll = () -> {
                renderUi.run();
                if (onChanged != null) {
                    onChanged.run();
                }
            };
            Runnable ensureMasterEnabled = () -> {
                if (!ForwardAttributionConfig.isEnabled()) {
                    ForwardAttributionConfig.setEnabled(true);
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            LinearLayout toggleCard = ui.card();

            masterSwRef[0] = ui.masterInline(toggleCard, Keys.ForwardAttribution, null,
                    ForwardAttributionConfig::isEnabled, ForwardAttributionConfig::setEnabled, refreshAll);
            ui.hint(toggleCard, Keys.CopyAttrScopeHint);

            toggleCard.addView(UiSheetComponents.createDivider(activity, p));
            syncTasks.add(buildChipRow(
                    ui, toggleCard, OPT_DEFAULT_MODE,
                    new String[]{
                            Translator.get(Keys.CopyAttrDefaultModeAsk),
                            Translator.get(Keys.CopyAttrPickerWithInfo),
                            Translator.get(Keys.CopyAttrPickerNative),
                            Translator.get(Keys.CopyAttrPickerMessageOnly)
                    },
                    new int[]{
                            ForwardAttributionFormatter.DEFAULT_MODE_ASK,
                            ForwardAttributionFormatter.DEFAULT_MODE_SOURCE,
                            ForwardAttributionFormatter.DEFAULT_MODE_NATIVE,
                            ForwardAttributionFormatter.DEFAULT_MODE_HIDE_SENDER
                    },
                    ForwardAttributionConfig::getDefaultForwardMode,
                    val -> {
                        if (val != ForwardAttributionFormatter.DEFAULT_MODE_ASK) ensureMasterEnabled.run();
                        ForwardAttributionConfig.setDefaultForwardMode(val);
                    },
                    refreshAll));

            ui.toggle(toggleCard, OPT_SERVER_FAST_FORWARD,
                    ForwardAttributionConfig::getServerFastForward,
                    v -> {
                        if (v) ensureMasterEnabled.run();
                        ForwardAttributionConfig.setServerFastForward(v);
                    },
                    refreshAll);

            ui.toggle(toggleCard, OPT_HIDE_SENDER,
                    ForwardAttributionConfig::getDefaultHideSender,
                    ForwardAttributionConfig::setDefaultHideSender,
                    refreshAll);

            LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            toggleLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(toggleCard, toggleLp);

            ui.sectionHeader(contentCard, Keys.CopyAttrContent,
                    Color.rgb(42, 133, 255), UiVectorIcons.ICON_MESSAGES);

            ui.toggle(contentCard, OPT_SENDER,
                    ForwardAttributionConfig::getShowSender, v -> { if (v) ensureMasterEnabled.run(); ForwardAttributionConfig.setShowSender(v); }, refreshAll);
            ui.toggle(contentCard, OPT_CHAT,
                    ForwardAttributionConfig::getShowChat, v -> { if (v) ensureMasterEnabled.run(); ForwardAttributionConfig.setShowChat(v); }, refreshAll);
            ui.toggle(contentCard, OPT_MESSAGE_ID,
                    ForwardAttributionConfig::getShowMsgId, v -> { if (v) ensureMasterEnabled.run(); ForwardAttributionConfig.setShowMsgId(v); }, refreshAll);
            ui.toggle(contentCard, OPT_DATE,
                    ForwardAttributionConfig::getShowDate, v -> { if (v) ensureMasterEnabled.run(); ForwardAttributionConfig.setShowDate(v); }, refreshAll);
            ui.toggle(contentCard, OPT_TIME,
                    ForwardAttributionConfig::getShowTime, v -> { if (v) ensureMasterEnabled.run(); ForwardAttributionConfig.setShowTime(v); }, refreshAll);
            ui.toggle(contentCard, OPT_LINKS,
                    ForwardAttributionConfig::getClickableLinks, v -> { if (v) ensureMasterEnabled.run(); ForwardAttributionConfig.setClickableLinks(v); }, refreshAll);

            LinearLayout.LayoutParams contentLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            contentLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(contentCard, contentLp);

            ui.sectionHeader(styleCard, Keys.CopyAttrStyleLayout,
                    Color.rgb(175, 82, 222), UiVectorIcons.ICON_UI);

            styleCard.addView(UiSheetComponents.createDivider(activity, p));
            syncTasks.add(buildChipRow(
                    ui, styleCard, OPT_PREFIX,
                    new String[]{
                            ForwardAttributionConfig.getForwardedPrefixLabel(),
                            ForwardAttributionConfig.getFromPrefixLabel(),
                            "\u21aa",
                            Translator.get(Keys.CopyAttrPrefixNone)
                    },
                    new int[]{
                            ForwardAttributionFormatter.PREFIX_FORWARDED,
                            ForwardAttributionFormatter.PREFIX_FROM,
                            ForwardAttributionFormatter.PREFIX_ARROW,
                            ForwardAttributionFormatter.PREFIX_NONE
                    },
                    ForwardAttributionConfig::getPrefixStyle,
                    val -> { ensureMasterEnabled.run(); ForwardAttributionConfig.setPrefixStyle(val); },
                    refreshAll));

            styleCard.addView(UiSheetComponents.createDivider(activity, p));
            syncTasks.add(buildChipRow(
                    ui, styleCard, OPT_STYLE,
                    new String[]{
                            Translator.get(Keys.CopyAttrStyleItalic),
                            Translator.get(Keys.CopyAttrStyleBold),
                            Translator.get(Keys.CopyAttrStyleQuote),
                            Translator.get(Keys.CopyAttrStylePlain)
                    },
                    new int[]{
                            ForwardAttributionFormatter.STYLE_ITALIC,
                            ForwardAttributionFormatter.STYLE_BOLD,
                            ForwardAttributionFormatter.STYLE_QUOTE,
                            ForwardAttributionFormatter.STYLE_PLAIN
                    },
                    ForwardAttributionConfig::getTextStyle,
                    val -> { ensureMasterEnabled.run(); ForwardAttributionConfig.setTextStyle(val); },
                    refreshAll));

            styleCard.addView(UiSheetComponents.createDivider(activity, p));
            syncTasks.add(buildChipRow(
                    ui, styleCard, OPT_POSITION,
                    new String[]{
                            Translator.get(Keys.CopyAttrPosTop),
                            Translator.get(Keys.CopyAttrPosBottom)
                    },
                    new int[]{
                            ForwardAttributionFormatter.POS_TOP,
                            ForwardAttributionFormatter.POS_BOTTOM
                    },
                    ForwardAttributionConfig::getPosition,
                    val -> { ensureMasterEnabled.run(); ForwardAttributionConfig.setPosition(val); },
                    refreshAll));

            styleCard.addView(UiSheetComponents.createDivider(activity, p));
            syncTasks.add(buildChipRow(
                    ui, styleCard, OPT_SPACING,
                    new String[]{
                            Translator.get(Keys.CopyAttrSpacingBlank),
                            Translator.get(Keys.CopyAttrSpacingCompact)
                    },
                    new int[]{
                            ForwardAttributionFormatter.SPACING_BLANK_LINE,
                            ForwardAttributionFormatter.SPACING_NEWLINE
                    },
                    ForwardAttributionConfig::getSpacing,
                    val -> { ensureMasterEnabled.run(); ForwardAttributionConfig.setSpacing(val); },
                    refreshAll));

            LinearLayout.LayoutParams styleLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            styleLp.topMargin = UiSheetComponents.dp(activity, 12);
            content.addView(styleCard, styleLp);

            renderUi.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderPreview(
            Context ctx,
            UiDesign.Palette p,
            TextView tv,
            ForwardAttributionFormatter.Config cfg) {
        ForwardAttributionFormatter.SourceMeta meta = new ForwardAttributionFormatter.SourceMeta(
                "Alice",
                "https://t.me/alice",
                true,
                "TeleVip Next Chat",
                "https://t.me/televipnext/1017577",
                1017577,
                System.currentTimeMillis() / 1000L,
                TimeZone.getDefault());
        ForwardAttributionFormatter.FormattedHeader header = ForwardAttributionFormatter.format(cfg, meta);
        String sampleBody = Translator.get(Keys.CopyAttrSampleMessage);
        ForwardAttributionFormatter.ComposedText composed = ForwardAttributionFormatter.compose(
                header, cfg, sampleBody, ForwardAttributionFormatter.MAX_TEXT_LENGTH, false);

        SpannableStringBuilder ssb = new SpannableStringBuilder(composed.text);
        if (header != null) {
            int totalLen = ssb.length();
            for (ForwardAttributionFormatter.EntitySpec spec : header.entities) {
                int start = spec.offset + composed.headerShift;
                int end = Math.min(totalLen, start + spec.length);
                if (start < 0 || end <= start) continue;

                switch (spec.kind) {
                    case ITALIC:
                        ssb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case BOLD:
                        ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case BLOCKQUOTE:
                        Object qSpan = new QuoteSpan(p.accentBlue, UiSheetComponents.dp(ctx, 3), UiSheetComponents.dp(ctx, 8));
                        ssb.setSpan(qSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        int quoteBg = Color.argb(p.light ? 20 : 34,
                                Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue));
                        ssb.setSpan(new BackgroundColorSpan(quoteBg), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                    case TEXT_URL:
                    case MENTION_NAME:
                        ssb.setSpan(new ForegroundColorSpan(p.tokens.accentText), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        ssb.setSpan(new UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        break;
                }
            }
        }
        tv.setText(ssb);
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
            LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lblLp.bottomMargin = UiSheetComponents.dp(activity, 8);
            section.addView(lblTv, lblLp);
        }

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        chipRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        final TextView[] chipViews = new TextView[titles.length];
        final float chipR = UiSheetComponents.dp(activity, 14);

        for (int i = 0; i < titles.length; i++) {
            final int val = values[i];
            TextView chip = new TextView(activity);
            chip.setText(titles[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTypeface(mediumTf);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setMinHeight(UiSheetComponents.dp(activity, 40));
            chip.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 9));

            chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipR));
            chip.setClipToOutline(true);
            UiDesign.attachPressScale(chip);

            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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

        scroll.addView(chipRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        section.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(section, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ui.bind(section, opt, label);

        return () -> {
            int cur = getter.get();
            for (int i = 0; i < chipViews.length; i++) {
                boolean selected = (values[i] == cur);
                chipViews[i].setTextColor(selected ? p.tokens.accentText : p.textSecondary);
                if (selected) {
                    GradientDrawable selBg = new GradientDrawable();
                    selBg.setCornerRadius(chipR);
                    selBg.setColor(p.accentSoft);
                    selBg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.8f)),
                            Color.argb(90, Color.red(p.accentBlue), Color.green(p.accentBlue), Color.blue(p.accentBlue)));
                    chipViews[i].setBackground(selBg);
                } else {
                    chipViews[i].setBackground(UiDesign.createPillDrawable(p, chipR));
                }
            }
        };
    }
}
