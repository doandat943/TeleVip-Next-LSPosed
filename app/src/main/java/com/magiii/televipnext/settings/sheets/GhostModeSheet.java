package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.NativeConfigController;
import com.magiii.televipnext.core.config.NativeFeatureTarget;
import com.magiii.televipnext.features.ghost.GhostChatMenu;
import com.magiii.televipnext.features.ghost.GhostConfig;
import com.magiii.televipnext.features.ghost.GhostMode;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Unified 2-tab bottom sheet for Ghost Mode Options &amp; Per-Chat Exceptions:
 * <ul>
 *     <li><b>Options</b>: Auto-mark-as-read triggers (on send / on reaction) and UI shortcuts
 *         (chat-list quick toggle button &amp; chat header badge).</li>
 *     <li><b>Exceptions</b>: Always Ghost, Always Visible, and Custom per-chat overrides.</li>
 * </ul>
 */
public final class GhostModeSheet {

    private static final UiOptionSpec OPT_MARK_READ_AFTER_SEND =
            UiOptionSpec.of("MarkReadAfterSend", Keys.MarkReadAfterSend);
    private static final UiOptionSpec OPT_MARK_READ_ON_REACTION =
            UiOptionSpec.of("MarkReadOnReaction", Keys.MarkReadOnReaction);
    private static final UiOptionSpec OPT_QUICK_TOGGLE =
            UiOptionSpec.of("QuickToggle", Keys.GhostQuickToggle);
    private static final UiOptionSpec OPT_CHAT_INDICATOR =
            UiOptionSpec.of("ChatIndicator", Keys.GhostChatIndicator);
    private static final UiOptionSpec OPT_ALWAYS_HIDE =
            UiOptionSpec.of("AlwaysHide", Keys.GhostAlwaysHide, Keys.GhostAlwaysHideDesc);
    private static final UiOptionSpec OPT_ALWAYS_VISIBLE =
            UiOptionSpec.of("AlwaysVisible", Keys.GhostAlwaysVisible, Keys.GhostAlwaysVisibleDesc);
    private static final UiOptionSpec OPT_CUSTOM_RULES =
            UiOptionSpec.of("CustomRules", Keys.GhostCustomRules, Keys.GhostCustomRulesDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.GhostMode, UiSheetSpec.TAB_PRIVACY, Keys.GhostModeSettings)
            .keywords("ghost exception override per chat mark read reaction quick toggle badge indicator")
            .options(
                    OPT_MARK_READ_AFTER_SEND,
                    OPT_MARK_READ_ON_REACTION,
                    OPT_QUICK_TOGGLE,
                    OPT_CHAT_INDICATOR,
                    OPT_ALWAYS_HIDE,
                    OPT_ALWAYS_VISIBLE,
                    OPT_CUSTOM_RULES)
            .build();

    private GhostModeSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.GhostMode), 0.88f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();

            UiBottomSheet.TabController tabs = ui.tabs(
                    Keys.GhostTabOptions,
                    Keys.GhostTabExceptions);
            LinearLayout optionsPage = tabs.pages[0];
            LinearLayout exceptionsPage = tabs.pages[1];

            final Runnable[] refreshExceptionsHolder = new Runnable[1];
            final Runnable[] refreshNativeChipHolder = new Runnable[1];
            Runnable notifyAll = () -> {
                GhostMode.init();
                GhostConfig.notifyUiStateChanged();
                if (refreshExceptionsHolder[0] != null) refreshExceptionsHolder[0].run();
                if (refreshNativeChipHolder[0] != null) refreshNativeChipHolder[0].run();
                if (onChanged != null) onChanged.run();
            };

            LinearLayout autoReadCard = ui.card();
            ui.sectionHeader(autoReadCard, Keys.GhostAutoReadSection,
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MESSAGES);

            addConfigToggleRow(ui, autoReadCard, ConfigManager.markReadAfterSend, OPT_MARK_READ_AFTER_SEND, notifyAll);
            refreshNativeChipHolder[0] = attachNativeMarkReadChipIfPresent(
                    activity, autoReadCard, ConfigManager.markReadAfterSend, p, rtl, notifyAll);
            addConfigToggleRow(ui, autoReadCard, ConfigManager.markReadOnReaction, OPT_MARK_READ_ON_REACTION, notifyAll);
            optionsPage.addView(autoReadCard, UiSheetComponents.matchWrap());

            LinearLayout shortcutsCard = ui.card();
            ui.sectionHeader(shortcutsCard, Keys.GhostShortcutsSection,
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_GHOST);

            addConfigToggleRow(ui, shortcutsCard, ConfigManager.ghostQuickToggle, OPT_QUICK_TOGGLE, notifyAll);
            addConfigToggleRow(ui, shortcutsCard, ConfigManager.ghostChatIndicator, OPT_CHAT_INDICATOR, notifyAll);
            optionsPage.addView(shortcutsCard, UiSheetComponents.topMarginLp(activity, 12));

            LinearLayout forceCard = buildModeCard(
                    activity, sheet, p, mediumTf, rtl,
                    Keys.GhostAlwaysHide, Keys.GhostAlwaysHideDesc,
                    Color.rgb(139, 107, 255), UiVectorIcons.ICON_GHOST,
                    GhostConfig.OVERRIDE_FORCE_GHOST, notifyAll);

            LinearLayout visibleCard = buildModeCard(
                    activity, sheet, p, mediumTf, rtl,
                    Keys.GhostAlwaysVisible, Keys.GhostAlwaysVisibleDesc,
                    Color.rgb(52, 199, 89), UiVectorIcons.ICON_MESSAGES,
                    GhostConfig.OVERRIDE_ALWAYS_VISIBLE, notifyAll);

            LinearLayout customCard = buildCustomCard(activity, p, mediumTf, rtl);

            refreshExceptionsHolder[0] = () -> {
                populateModeChips(activity, p, mediumTf, rtl, forceCard, GhostConfig.OVERRIDE_FORCE_GHOST, notifyAll);
                populateModeChips(activity, p, mediumTf, rtl, visibleCard, GhostConfig.OVERRIDE_ALWAYS_VISIBLE, notifyAll);
                populateCustomChips(activity, p, mediumTf, rtl, customCard, notifyAll);
            };

            exceptionsPage.addView(forceCard, UiSheetComponents.matchWrap());
            exceptionsPage.addView(visibleCard, UiSheetComponents.topMarginLp(activity, 12));
            exceptionsPage.addView(customCard, UiSheetComponents.topMarginLp(activity, 12));

            refreshExceptionsHolder[0].run();
            ui.bind(forceCard, OPT_ALWAYS_HIDE);
            ui.bind(visibleCard, OPT_ALWAYS_VISIBLE);
            ui.bind(customCard, OPT_CUSTOM_RULES);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void addConfigToggleRow(
            UiSheetScope ui,
            LinearLayout card,
            ConfigItem item,
            UiOptionSpec opt,
            Runnable onChanged) {
        if (item == null) return;
        String title = Translator.get(opt.titleKey);
        String desc = opt.descKey != null
                ? Translator.get(opt.descKey)
                : Translator.getOrDefault(opt.titleKey + "Desc", null);
        ui.toggleText(
                card, opt.id, title, desc,
                item::isEnable,
                val -> {
                    item.setEnable(val);
                    item.run();
                },
                onChanged,
                true);
    }

    private static Runnable attachNativeMarkReadChipIfPresent(
            Activity activity,
            LinearLayout card,
            ConfigItem item,
            UiDesign.Palette p,
            boolean rtl,
            Runnable notifyAll) {
        if (item == null || !item.hasNativeEquivalent()) {
            return null;
        }
        NativeFeatureTarget target = item.getNativeTarget();
        if (target == null) return null;
        boolean jumpable = target.isJumpable();
        boolean hasBinding = target.nativeConfigBinding != null;
        String clientName = ClientManager.getCurrentDisplayName(activity);

        LinearLayout chipHolder = new LinearLayout(activity);
        chipHolder.setOrientation(LinearLayout.HORIZONTAL);
        chipHolder.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        int padH = AndroidHelpers.dp(activity, 16);
        chipHolder.setPadding(padH, 0, padH, AndroidHelpers.dp(activity, 10));

        UiDesign.InlineBadge badge = UiDesign.createInlineBadge(
                activity,
                jumpable ? UiVectorIcons.openInClientIcon(p.nativeChipText, rtl) : null,
                null,
                rtl);
        chipHolder.addView(badge.root, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(chipHolder, UiSheetComponents.matchWrap());

        Runnable refresh = () -> {
            if (!jumpable && !hasBinding) {
                badge.label.setText(Translator.get(Keys.NativeBuiltInHintNoJump, clientName));
                badge.applyColors(p.nativeMutedPillBg, Color.TRANSPARENT, p.textMuted);
                return;
            }
            Boolean nativeOn = NativeConfigController.getNativeEnabled(activity, target);
            if (Boolean.TRUE.equals(nativeOn)) {
                badge.label.setText(Translator.get(Keys.NativeBuiltInHintOn, clientName));
                if (item.isEnable()) {
                    badge.applyColors(p.nativeChipConflictBg, p.nativeChipConflictBorder, p.nativeChipConflictText);
                } else {
                    badge.applyColors(p.nativeChipOnBg, p.nativeChipOnBorder, p.nativeChipOnText);
                }
            } else if (Boolean.FALSE.equals(nativeOn)) {
                badge.label.setText(Translator.get(Keys.NativeBuiltInHintOff, clientName));
                badge.applyColors(p.nativeChipOffBg, p.nativeChipOffBorder, p.nativeChipOffText);
            } else {
                badge.label.setText(Translator.get(Keys.NativeBuiltInHint, clientName));
                badge.applyColors(p.nativeChipBg, p.nativeChipBorder, p.nativeChipText);
            }
        };
        refresh.run();

        if (jumpable || hasBinding) {
            badge.root.setForeground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 7)));
            UiDesign.attachPressScale(badge.root);
            badge.root.setOnClickListener(v -> {
                Boolean current = hasBinding ? NativeConfigController.getNativeEnabled(activity, target) : null;
                if (current != null) {
                    boolean next = !current;
                    if (NativeConfigController.setNativeEnabled(activity, target, next)) {
                        if (next && !ConfigManager.isAllowNativeClientFeatures() && item.isEnable()) {
                            item.setEnable(false);
                        }
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        Toast.makeText(activity,
                                Translator.get(next ? Keys.NativeQuickToggledOn : Keys.NativeQuickToggledOff, clientName),
                                Toast.LENGTH_SHORT).show();
                        notifyAll.run();
                        return;
                    }
                }
                if (jumpable) {
                    NativeFeatureNavigator.navigate(activity, target, clientName);
                }
            });
            badge.root.setOnLongClickListener(v -> {
                if (jumpable) {
                    NativeFeatureNavigator.navigate(activity, target, clientName);
                    return true;
                }
                return false;
            });
        }
        return refresh;
    }

    private static LinearLayout buildModeCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String titleKey,
            String descKey,
            int badgeColor,
            int badgeIcon,
            int mode,
            Runnable onUpdated) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);

        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(titleKey), badgeColor, badgeIcon));

        TextView descTv = new TextView(activity);
        descTv.setText(Translator.get(descKey));
        descTv.setTextColor(p.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        descTv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1.0f);
        descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = UiSheetComponents.matchWrap();
        descLp.setMargins(UiSheetComponents.dp(activity, 16), 0,
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 8));
        card.addView(descTv, descLp);

        LinearLayout chipsHolder = new LinearLayout(activity);
        chipsHolder.setOrientation(LinearLayout.VERTICAL);
        chipsHolder.setTag("chips_holder");
        LinearLayout.LayoutParams chLp = UiSheetComponents.matchWrap();
        chLp.setMargins(UiSheetComponents.dp(activity, 16), 0,
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 8));
        card.addView(chipsHolder, chLp);

        UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, card,
                "+ " + Translator.get(Keys.GhostAddChat), p.tokens.accentText, true,
                () -> openPicker(activity, sheet, p, mediumTf, rtl, titleKey, mode, onUpdated));

        return card;
    }

    private static LinearLayout buildCustomCard(
            Activity activity, UiDesign.Palette p, Typeface mediumTf, boolean rtl) {
        LinearLayout card = UiSheetComponents.createCard(activity, p);

        card.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.GhostCustomRules),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_SPARKLES));

        TextView descTv = new TextView(activity);
        descTv.setText(Translator.get(Keys.GhostCustomRulesDesc));
        descTv.setTextColor(p.textSecondary);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        descTv.setLineSpacing(UiSheetComponents.dp(activity, 2f), 1.0f);
        descTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        descTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams descLp = UiSheetComponents.matchWrap();
        descLp.setMargins(UiSheetComponents.dp(activity, 16), 0,
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 8));
        card.addView(descTv, descLp);

        LinearLayout chipsHolder = new LinearLayout(activity);
        chipsHolder.setOrientation(LinearLayout.VERTICAL);
        chipsHolder.setTag("chips_holder");
        LinearLayout.LayoutParams chLp = UiSheetComponents.matchWrap();
        chLp.setMargins(UiSheetComponents.dp(activity, 16), 0,
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 12));
        card.addView(chipsHolder, chLp);

        return card;
    }

    private static void populateModeChips(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            int mode,
            Runnable onUpdated) {
        LinearLayout holder = card.findViewWithTag("chips_holder");
        if (holder == null) return;
        holder.removeAllViews();

        int account = UserConfig.getSelectedAccount();
        Map<Long, String> dialogs = GhostConfig.getDialogsWithMode(mode);
        UiWrapFlowLayout group = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
        int visibleCount = 0;
        for (Map.Entry<Long, String> e : dialogs.entrySet()) {
            final long did = e.getKey();
            if (HiddenChatsSession.shouldConcealDialog(account, did)) continue;
            String resolved = UiChatPickerPage.resolveChatDisplayName(did, e.getValue());
            final String display = (resolved != null && !resolved.isEmpty()) ? resolved : ("Chat " + did);

            TextView chip = buildChip(activity, p, mediumTf, display + "  \u00D7");
            chip.setOnClickListener(v -> new UiDialog.Builder(activity)
                    .setTitle(display)
                    .setMessage(Translator.get(Keys.GhostRemoveExceptionConfirm))
                    .setPositiveButton(Translator.get(Keys.CommonConfirm), () -> {
                        GhostConfig.removeChatOverride(did);
                        onUpdated.run();
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show());
            group.addView(chip);
            visibleCount++;
        }
        if (visibleCount == 0) {
            addEmptyHint(activity, p, rtl, holder);
            return;
        }
        holder.addView(group, UiSheetComponents.matchWrap());
    }

    private static void populateCustomChips(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            Runnable onUpdated) {
        LinearLayout holder = card.findViewWithTag("chips_holder");
        if (holder == null) return;
        holder.removeAllViews();

        Map<Long, GhostConfig.OverrideEntry> custom = GhostConfig.getCustomDialogs();
        UiWrapFlowLayout group = new UiWrapFlowLayout(activity, 8f, 8f, rtl);
        int account = UserConfig.getSelectedAccount();
        int visibleCount = 0;
        for (Map.Entry<Long, GhostConfig.OverrideEntry> e : custom.entrySet()) {
            final long did = e.getKey();
            if (HiddenChatsSession.shouldConcealDialog(account, did)) continue;
            GhostConfig.OverrideEntry entry = e.getValue();
            String display = UiChatPickerPage.resolveChatDisplayName(did, entry.title);
            if (display == null || display.isEmpty()) display = "Chat " + did;

            TextView chip = buildChip(activity, p, mediumTf, display + "  \u2699");
            chip.setOnClickListener(v -> GhostChatMenu.showPerChatGhostDialog(account, did, onUpdated));
            group.addView(chip);
            visibleCount++;
        }
        card.setVisibility(visibleCount == 0 ? View.GONE : View.VISIBLE);
        if (visibleCount == 0) return;
        holder.addView(group, UiSheetComponents.matchWrap());
    }

    private static TextView buildChip(Activity activity, UiDesign.Palette p, Typeface mediumTf, String text) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextColor(p.textPrimary);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        chip.setTypeface(mediumTf);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chip.setMinimumHeight(UiSheetComponents.dp(activity, 40));
        chip.setPadding(UiSheetComponents.dp(activity, 13), UiSheetComponents.dp(activity, 9),
                UiSheetComponents.dp(activity, 13), UiSheetComponents.dp(activity, 9));
        float radius = UiSheetComponents.dp(activity, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.accentSoft);
        bg.setCornerRadius(radius);
        chip.setBackground(bg);
        chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, radius));
        chip.setClipToOutline(true);
        UiDesign.attachPressScale(chip);
        return chip;
    }

    private static void addEmptyHint(Activity activity, UiDesign.Palette p, boolean rtl, LinearLayout holder) {
        TextView emptyTv = new TextView(activity);
        emptyTv.setText(Translator.get(Keys.GhostNoExceptions));
        emptyTv.setTextColor(p.textSecondary);
        emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        emptyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        emptyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        holder.addView(emptyTv, UiSheetComponents.matchWrap());
    }

    private static void openPicker(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String titleKey,
            int mode,
            Runnable onUpdated) {
        UiChatPickerPage.open(
                activity,
                sheet,
                p,
                mediumTf,
                rtl,
                Translator.get(titleKey),
                new UiChatPickerPage.SelectionAdapter() {
                    @Override
                    public Map<Long, String> getSelectedSnapshot() {
                        return GhostConfig.getDialogsWithMode(mode);
                    }

                    @Override
                    public boolean isSelected(long dialogId) {
                        return GhostConfig.getChatOverride(dialogId) == mode;
                    }

                    @Override
                    public void setSelected(long dialogId, String title, boolean selected) {
                        if (selected) {
                            GhostConfig.setChatOverride(dialogId, mode, title);
                        } else if (GhostConfig.getChatOverride(dialogId) == mode) {
                            GhostConfig.removeChatOverride(dialogId);
                        }
                    }
                },
                onUpdated);
    }
}
