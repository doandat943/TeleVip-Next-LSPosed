package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetSchema;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig;
import com.magiii.televipnext.features.ui.chatappearance.ChatScreenConfig.ChatGestureAction;

import java.util.function.Consumer;

/**
 * Declarative bottom sheet for Chat Screen &amp; Declutter:
 * UI declutter switches, chat gesture actions (double-tap, swipe, side button),
 * reactions behavior, and sticker time/cache/scale options.
 */
public final class ChatScreenSheet {

    private static final UiSheetSchema<ChatScreenConfig.State> SCHEMA = UiSheetSchema
            .<ChatScreenConfig.State>row(Keys.ChatScreen, UiSheetSpec.TAB_APPEARANCE, Keys.InterfaceLayoutSettings)
            .keywords("chat appearance declutter pinned bar message greeting stickers channel share bar buttons send as reactions double tap swipe slide side button gesture action reply translate forward copy save bookmark details edit delete ai picker effect sticker scale size cache time")
            .sheetHeight(0.90f, 660)
            .state(ChatScreenConfig::loadCopy, ChatScreenConfig::save)
            .pinnedMaster(s -> s.enabled, (s, v) -> s.enabled = v)
            .card(Keys.ChatScreenElementsSection, 0xFFAF52DE, UiVectorIcons.ICON_UI, c -> c
                    .toggle("HidePinnedBar", Keys.HidePinnedMessages, Keys.HidePinnedMessagesDesc,
                            s -> s.hidePinnedBar, (s, v) -> s.hidePinnedBar = v)
                    .toggle("HideGreetingStickers", Keys.ChatScreenHideGreetingStickers, Keys.ChatScreenHideGreetingStickersDesc,
                            s -> s.hideGreetingStickers, (s, v) -> s.hideGreetingStickers = v)
                    .toggle("HideChannelShare", Keys.ChatScreenHideChannelShare, Keys.ChatScreenHideChannelShareDesc,
                            s -> s.hideChannelShareButton, (s, v) -> s.hideChannelShareButton = v)
                    .toggle("HideChannelBarButtons", Keys.ChatScreenHideChannelBarButtons, Keys.ChatScreenHideChannelBarButtonsDesc,
                            s -> s.hideChannelBarButtons, (s, v) -> s.hideChannelBarButtons = v)
                    .toggle("HideSendAs", Keys.ChatScreenHideSendAs, Keys.ChatScreenHideSendAsDesc,
                            s -> s.hideSendAsButton, (s, v) -> s.hideSendAsButton = v))
            .card(Keys.ChatScreenGesturesSection, 0xFF785CF6, UiVectorIcons.ICON_MESSAGES, c -> c
                    .value("DoubleTapAction", Keys.ChatGestureDoubleTap, Keys.ChatGestureDoubleTapDesc,
                            s -> formatActionLabel(s.effectiveDoubleTapAction(), Keys.ChatGestureDefaultReaction),
                            (act, p, s, ensureMaster, persist) -> showActionPicker(
                                    act, p, Keys.ChatGestureDoubleTap,
                                    ChatGestureAction.DOUBLE_TAP_OPTIONS,
                                    s.effectiveDoubleTapAction(),
                                    Keys.ChatGestureDefaultReaction,
                                    chosen -> {
                                        s.setDoubleTapAction(chosen);
                                        if (chosen != ChatGestureAction.DEFAULT) ensureMaster.run();
                                        persist.run();
                                    }))
                    .value("SwipeAction", Keys.ChatGestureSwipe, Keys.ChatGestureSwipeDesc,
                            s -> formatActionLabel(s.effectiveSwipeAction(), Keys.ChatGestureDefaultReply),
                            (act, p, s, ensureMaster, persist) -> showActionPicker(
                                    act, p, Keys.ChatGestureSwipe,
                                    ChatGestureAction.SWIPE_OPTIONS,
                                    s.effectiveSwipeAction(),
                                    Keys.ChatGestureDefaultReply,
                                    chosen -> {
                                        s.setSwipeAction(chosen);
                                        if (chosen != ChatGestureAction.DEFAULT) ensureMaster.run();
                                        persist.run();
                                    }))
                    .value("SideButtonAction", Keys.ChatGestureSideButton, Keys.ChatGestureSideButtonDesc,
                            s -> formatActionLabel(s.effectiveSideButtonAction(), Keys.ChatGestureDefaultOff),
                            (act, p, s, ensureMaster, persist) -> showActionPicker(
                                    act, p, Keys.ChatGestureSideButton,
                                    ChatGestureAction.SIDE_BUTTON_OPTIONS,
                                    s.effectiveSideButtonAction(),
                                    Keys.ChatGestureDefaultOff,
                                    chosen -> {
                                        s.setSideButtonAction(chosen);
                                        if (chosen != ChatGestureAction.DEFAULT) ensureMaster.run();
                                        persist.run();
                                    })))
            .card(Keys.ChatScreenReactionsSection, 0xFFFF8A34, UiVectorIcons.ICON_SPARKLES, c -> c
                    .toggle("TurnOffReactionEffects", Keys.ChatScreenTurnOffReactionEffects, Keys.ChatScreenTurnOffReactionEffectsDesc,
                            s -> s.turnOffReactionEffects, (s, v) -> s.turnOffReactionEffects = v)
                    .toggle("HideReactions", Keys.ChatScreenHideReactions, Keys.ChatScreenHideReactionsDesc,
                            s -> s.hideReactionsUnderMessages, (s, v) -> s.hideReactionsUnderMessages = v))
            .card(Keys.ChatScreenStickersSection, 0xFF0EA5E9, UiVectorIcons.ICON_SPARKLES, c -> c
                    .toggle("HideTimeOnStickers", Keys.ChatScreenHideTimeOnStickers, Keys.ChatScreenHideTimeOnStickersDesc,
                            s -> s.hideTimeOnStickers, (s, v) -> s.hideTimeOnStickers = v)
                    .toggle("KeepStickersCache", Keys.ChatScreenKeepStickersCache, Keys.ChatScreenKeepStickersCacheDesc,
                            s -> s.keepDownloadedStickers, (s, v) -> s.keepDownloadedStickers = v)
                    .intValue("StickerScale", Keys.ChatScreenStickerScale, null,
                            ChatScreenConfig.MIN_STICKER_SCALE, ChatScreenConfig.MAX_STICKER_SCALE, 5,
                            ChatScreenConfig.STICKER_SCALE_PRESETS, true,
                            v -> v + "%",
                            s -> ChatScreenConfig.normalizeStickerScale(s.stickerScalePercent),
                            (s, v) -> s.stickerScalePercent = v))
            .build();

    public static final UiSheetSpec SPEC = SCHEMA.toSpec();

    private ChatScreenSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        SCHEMA.show(ctx, p, onChanged);
    }

    private static String formatActionLabel(ChatGestureAction action, String defaultLabelKey) {
        if (action == null || action == ChatGestureAction.DEFAULT) {
            return Translator.get(defaultLabelKey);
        }
        return Translator.get(action.labelKey);
    }

    private static void showActionPicker(
            Activity activity,
            UiDesign.Palette p,
            String titleKey,
            ChatGestureAction[] options,
            ChatGestureAction current,
            String defaultLabelKey,
            Consumer<ChatGestureAction> onPicked) {
        if (activity == null || activity.isFinishing() || options == null) return;
        Typeface mediumTf = AndroidHelpers.mediumTypeface();
        boolean rtl = Translator.isRtl();
        UiBottomSheet picker = UiBottomSheet.create(
                activity, p, mediumTf, Translator.get(titleKey), null, 0.78f, 600);
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        for (int i = 0; i < options.length; i++) {
            final ChatGestureAction opt = options[i];
            if (i > 0) {
                card.addView(UiSheetComponents.createDivider(activity, p));
            }
            String label = formatActionLabel(opt, defaultLabelKey);
            boolean selected = opt == current;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(UiSheetComponents.dp(activity, 48));
            row.setPadding(
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 10),
                    UiSheetComponents.dp(activity, 16),
                    UiSheetComponents.dp(activity, 10));
            row.setBackground(UiDesign.createRowRipple(p.ripple));

            TextView tv = new TextView(activity);
            tv.setText(label);
            tv.setTextColor(selected ? p.tokens.accentText : p.textPrimary);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            tv.setTypeface(selected ? mediumTf : Typeface.DEFAULT);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (selected) {
                TextView check = new TextView(activity);
                check.setText("\u2713");
                check.setTextColor(p.accentBlue);
                check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
                check.setTypeface(mediumTf);
                LinearLayout.LayoutParams cLp = UiSheetComponents.wrapWrap();
                cLp.setMarginStart(UiSheetComponents.dp(activity, 10));
                row.addView(check, cLp);
            }

            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                picker.dismiss();
                if (onPicked != null) onPicked.accept(opt);
            });
            card.addView(row, UiSheetComponents.matchWrap());
        }
        picker.content.addView(card, UiSheetComponents.matchWrap());
        picker.present(p.light);
    }
}
