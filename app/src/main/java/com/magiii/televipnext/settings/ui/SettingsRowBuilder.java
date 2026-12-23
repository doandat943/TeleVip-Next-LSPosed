package com.magiii.televipnext.settings.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Dialog;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.NativeFeatureTarget;
import com.magiii.televipnext.features.privacy.hidephone.HidePhone;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.ui.RestartTrampolineActivity;
import com.magiii.televipnext.core.utils.Utils;

import java.util.ArrayList;
import java.util.List;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;
import com.magiii.televipnext.settings.SettingsScreenSchema;
/**
 * Package-internal builders for switch rows, expandable group rows, picker/action rows,
 * and section footnotes rendered by {@link SettingsActivity}.
 */
final class SettingsRowBuilder {

    private SettingsRowBuilder() {}

    static View buildSwitchItemContainer(
            SettingsActivity host,
            SettingsScreenSchema.RowSpec spec,
            ConfigItem item,
            UiDesign.Palette p,
            boolean hideTopDivider) {
        LinearLayout wrapper = new LinearLayout(host.context);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        if (!hideTopDivider) {
            wrapper.addView(host.createHairlineDivider(p));
        }

        LinearLayout row = new LinearLayout(host.context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(16), host.dp(13), host.dp(16), host.dp(13));
        row.setMinimumHeight(host.dp(52));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(host.context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(host.context);
        titleTv.setText(Translator.get(item.getKey()));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        boolean supported = item.isSupported();
        boolean lockedOn = supported && item.isLockedEnabled();
        String subtitle = buildSubtitleText(item);
        if (!supported && item.getUnsupportedReasonKey() != null) {
            String reason = Translator.get(item.getUnsupportedReasonKey());
            subtitle = (subtitle != null && !subtitle.isEmpty()) ? (subtitle + "\n" + reason) : reason;
        } else if (lockedOn && item.getLockedEnabledReasonKey() != null) {
            String reason = Translator.get(item.getLockedEnabledReasonKey());
            subtitle = (subtitle != null && !subtitle.isEmpty()) ? (subtitle + "\n" + reason) : reason;
        }
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(host.context);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subTv.setLineSpacing(host.dp(2f), 1.0f);
            subTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = host.dp(2.5f);
            textCol.addView(subTv, subLp);
        }
        if (supported && !lockedOn && item.isRestartRequired()) {
            attachRestartRequiredBadge(host, textCol, p);
        }
        if (supported && !lockedOn && item.hasNativeEquivalent()) {
            host.nativeChipController.attachNativeHintChip(textCol, item, item.getNativeTarget(), p);
        }

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(host.context, supported && item.isEnable(), p);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(host.dp(48), host.dp(28));
        if (host.isRtl) {
            swLp.rightMargin = host.dp(14);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = host.dp(14);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        final String itemKey = item.getKey();
        if (supported && !lockedOn && itemKey != null) {
            host.rowUiSyncRunners.put(itemKey, () -> sw.setChecked(item.isEnable(), true));
        }

        if (!supported || lockedOn) {
            sw.setDisabled(true);
            row.setAlpha(lockedOn ? 0.52f : 0.45f);
            row.setEnabled(false);
            row.setClickable(false);
            row.setBackground(null);
        } else {
            final SettingsScreenSchema.ConfirmSpec confirmSpec = spec != null ? spec.confirmBeforeEnable : null;
            row.setOnClickListener(v -> {
                if (sw.isDisabled()) return;
                boolean next = !sw.isChecked();
                if (confirmSpec != null && next) {
                    new UiDialog.Builder(host.context)
                            .setTitle(Translator.get(confirmSpec.titleKey))
                            .setMessage(Translator.get(confirmSpec.messageKey))
                            .setPositiveButton(Translator.get(confirmSpec.confirmBtnKey), () -> {
                                sw.setChecked(true, true);
                                sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                item.setEnable(true);
                                runAndRefreshLiveUi(item);
                                if (confirmSpec.restartHostAfterConfirm) {
                                    RestartTrampolineActivity.restartHost(Utils.getCurrentActivity());
                                }
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                    return;
                }
                sw.setChecked(next, true);
                sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                item.setEnable(next);
                DiagnosticLogBuffer.recordBreadcrumbDefault("Toggle", itemKey + "=" + next);
                runAndRefreshLiveUi(item);
                if (next) {
                    host.nativeChipController.onTeleVipItemEnabled(item);
                } else {
                    host.nativeChipController.refreshNativeChipStates();
                }
                host.updateHeaderRestartIndicator();
            });
        }

        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, itemKey, Translator.get(itemKey),
                msg -> host.showFloatingToast(msg, 2100L));
        wrapper.addView(row);
        host.searchController.registerSearchEntry(itemKey, row, Translator.get(itemKey), subtitle, null, null);
        return wrapper;
    }

    static View buildExpandableItemContainer(
            SettingsActivity host, ConfigItem parentItem, UiDesign.Palette p, boolean hideTopDivider) {
        List<ConfigItem> children = parentItem.getChildren();

        final int totalSwitchChildren = parentItem.getActiveSwitchChildCount();
        final int initialEnabled = parentItem.getEnabledActiveSwitchChildCount();
        parentItem.setEnable(initialEnabled > 0);

        LinearLayout wrapper = new LinearLayout(host.context);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        if (!hideTopDivider) {
            wrapper.addView(host.createHairlineDivider(p));
        }

        LinearLayout childrenContainer = new LinearLayout(host.context);
        childrenContainer.setOrientation(LinearLayout.VERTICAL);
        childrenContainer.setVisibility(View.GONE);

        LinearLayout parentRow = new LinearLayout(host.context);
        parentRow.setOrientation(LinearLayout.HORIZONTAL);
        parentRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        parentRow.setGravity(Gravity.CENTER_VERTICAL);
        parentRow.setPadding(host.dp(16), host.dp(13), host.dp(16), host.dp(13));
        parentRow.setMinimumHeight(host.dp(52));
        parentRow.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(host.context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout titleRow = new LinearLayout(host.context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = new TextView(host.context);
        titleTv.setText(Translator.get(parentItem.getKey()));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams titleTvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);

        final UiDesign.ValuePillBadge countBadge = totalSwitchChildren > 0
                ? UiDesign.createCompactExpandableCountPill(
                        host.context, p, initialEnabled + "/" + totalSwitchChildren, host.isRtl)
                : null;
        if (countBadge != null) {
            LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (host.isRtl) {
                badgeLp.rightMargin = host.dp(8);
                titleRow.addView(countBadge.root, badgeLp);
                titleRow.addView(titleTv, titleTvLp);
            } else {
                badgeLp.leftMargin = host.dp(8);
                titleRow.addView(titleTv, titleTvLp);
                titleRow.addView(countBadge.root, badgeLp);
            }
        } else {
            titleRow.addView(titleTv, titleTvLp);
        }

        LinearLayout.LayoutParams titleRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleRowLp.gravity = host.isRtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(titleRow, titleRowLp);

        String subtitle = buildSubtitleText(parentItem);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(host.context);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subTv.setLineSpacing(host.dp(2f), 1.0f);
            subTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = host.dp(2.5f);
            textCol.addView(subTv, subLp);
        }
        if (parentItem.isRestartRequired()) {
            attachRestartRequiredBadge(host, textCol, p);
        }
        NativeFeatureTarget unifiedNativeTarget = parentItem.getUnifiedNativeEquivalentChildrenTarget();
        if (unifiedNativeTarget != null) {
            host.nativeChipController.attachNativeHintChip(textCol, parentItem, unifiedNativeTarget, p);
        }

        UiDesign.PillSwitchView parentSw = new UiDesign.PillSwitchView(host.context, initialEnabled > 0, p);
        FrameLayout parentSwHitZone = new FrameLayout(host.context);
        parentSwHitZone.setMinimumWidth(host.dp(52));
        parentSwHitZone.setMinimumHeight(host.dp(44));
        parentSwHitZone.setForeground(UiDesign.createPillRippleOverlay(p.ripple, host.dp(12)));
        parentSwHitZone.addView(parentSw, new FrameLayout.LayoutParams(
                host.dp(48), host.dp(28), Gravity.CENTER));
        View vDivider = new View(host.context);
        vDivider.setBackgroundColor(p.divider);
        LinearLayout.LayoutParams vDivLp = new LinearLayout.LayoutParams(Math.max(1, host.dp(0.7f)), host.dp(26));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams pSwLp = new LinearLayout.LayoutParams(host.dp(52), host.dp(44));
        if (host.isRtl) {
            pSwLp.rightMargin = host.dp(10);
            textLp.leftMargin = host.dp(12);
            parentRow.addView(parentSwHitZone, pSwLp);
            parentRow.addView(vDivider, vDivLp);
            parentRow.addView(textCol, textLp);
        } else {
            textLp.rightMargin = host.dp(12);
            pSwLp.leftMargin = host.dp(10);
            parentRow.addView(textCol, textLp);
            parentRow.addView(vDivider, vDivLp);
            parentRow.addView(parentSwHitZone, pSwLp);
        }

        wrapper.addView(parentRow);
        wrapper.addView(childrenContainer);

        final UiDesign.PillSwitchView[] childSwitches = children != null
                ? new UiDesign.PillSwitchView[children.size()]
                : new UiDesign.PillSwitchView[0];

        final Runnable syncExpandableUi = () -> {
            int count = 0;
            if (children != null) {
                for (int i = 0; i < children.size(); i++) {
                    ConfigItem c = children.get(i);
                    if (c == null || c.getType() != ConfigItem.SWITCH || !c.isSupported()) continue;
                    boolean on = c.isEnable();
                    if (on) count++;
                    if (childSwitches[i] != null) childSwitches[i].setChecked(on, true);
                }
            }
            parentItem.setEnable(count > 0);
            parentSw.setChecked(count > 0, true);
            if (countBadge != null) {
                countBadge.label.setText(count + "/" + totalSwitchChildren);
            }
        };
        if (parentItem.getKey() != null) {
            host.rowUiSyncRunners.put(parentItem.getKey(), syncExpandableUi);
        }

        final boolean[] childrenBuilt = {false};
        if (children != null) {
            for (int i = 0; i < children.size(); i++) {
                ConfigItem child = children.get(i);
                boolean childSupported = child.isSupported();
                boolean childLockedOn = childSupported && child.isLockedEnabled();
                if (childSupported && !childLockedOn && child.getKey() != null) {
                    host.rowUiSyncRunners.put(child.getKey(), syncExpandableUi);
                }
                host.searchController.registerDeferredSearchEntry(
                        child.getKey(),
                        Translator.get(child.getKey()),
                        formatChildSubtitle(child, childSupported, childLockedOn),
                        parentItem.getKey());
            }
        }

        final Runnable ensureChildrenBuilt = () -> {
            if (childrenBuilt[0] || children == null) return;
            childrenBuilt[0] = true;
            for (int i = 0; i < children.size(); i++) {
                final ConfigItem child = children.get(i);

                childrenContainer.addView(host.createHairlineDivider(p, host.dp(32)));

                LinearLayout childRow = new LinearLayout(host.context);
                childRow.setOrientation(LinearLayout.HORIZONTAL);
                childRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                childRow.setGravity(Gravity.CENTER_VERTICAL);
                childRow.setPadding(
                        host.isRtl ? host.dp(16) : host.dp(32),
                        host.dp(13),
                        host.isRtl ? host.dp(32) : host.dp(16),
                        host.dp(13));
                childRow.setMinimumHeight(host.dp(50));
                childRow.setBackground(UiDesign.createRowRipple(p.ripple));

                LinearLayout cTextCol = new LinearLayout(host.context);
                cTextCol.setOrientation(LinearLayout.VERTICAL);
                cTextCol.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);

                TextView childTitle = new TextView(host.context);
                childTitle.setText(Translator.get(child.getKey()));
                childTitle.setTextColor(p.textPrimary);
                childTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
                childTitle.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
                childTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                cTextCol.addView(childTitle);
                boolean childSupported = child.isSupported();
                boolean childLockedOn = childSupported && child.isLockedEnabled();
                String childSub = formatChildSubtitle(child, childSupported, childLockedOn);
                if (childSub != null && !childSub.isEmpty()) {
                    TextView childSubTv = new TextView(host.context);
                    childSubTv.setText(childSub);
                    childSubTv.setTextColor(p.textSecondary);
                    childSubTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                    childSubTv.setLineSpacing(host.dp(1.5f), 1.0f);
                    childSubTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
                    childSubTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    LinearLayout.LayoutParams csLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    csLp.topMargin = host.dp(2f);
                    cTextCol.addView(childSubTv, csLp);
                }
                if (childSupported && !childLockedOn && child.isRestartRequired()) {
                    attachRestartRequiredBadge(host, cTextCol, p);
                }
                if (childSupported && !childLockedOn && child.hasNativeEquivalent()) {
                    host.nativeChipController.attachNativeHintChip(cTextCol, child, child.getNativeTarget(), p);
                }

                UiDesign.PillSwitchView childSw = new UiDesign.PillSwitchView(host.context, childSupported && child.isEnable(), p);
                childSwitches[i] = childSw;
                LinearLayout.LayoutParams cTextLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                LinearLayout.LayoutParams cSwLp = new LinearLayout.LayoutParams(host.dp(48), host.dp(28));
                if (host.isRtl) {
                    cSwLp.rightMargin = host.dp(14);
                    childRow.addView(childSw, cSwLp);
                    childRow.addView(cTextCol, cTextLp);
                } else {
                    cTextLp.rightMargin = host.dp(14);
                    childRow.addView(cTextCol, cTextLp);
                    childRow.addView(childSw, cSwLp);
                }

                if (!childSupported || childLockedOn) {
                    childSw.setDisabled(true);
                    childRow.setAlpha(childLockedOn ? 0.52f : 0.45f);
                    childRow.setEnabled(false);
                    childRow.setClickable(false);
                    childRow.setBackground(null);
                } else {
                    childRow.setOnClickListener(v -> {
                        boolean next = !childSw.isChecked();
                        child.setEnable(next);
                        DiagnosticLogBuffer.recordBreadcrumbDefault("Toggle", child.getKey() + "=" + next);
                        syncExpandableUi.run();
                        childSw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        runAndRefreshLiveUi(child);
                        if (next) {
                            host.nativeChipController.onTeleVipItemEnabled(child);
                        } else {
                            host.nativeChipController.refreshNativeChipStates();
                        }
                        host.updateHeaderRestartIndicator();
                    });
                }

                SettingsDeepLinkHooks.attachCopyLongClick(
                        childRow, host.context, child.getKey(), Translator.get(child.getKey()),
                        msg -> host.showFloatingToast(msg, 2100L));
                childrenContainer.addView(childRow);
                host.searchController.bindSearchRowView(child.getKey(), childRow);
            }
        };

        parentSwHitZone.setOnClickListener(v -> {
            boolean next = !parentSw.isChecked();
            parentSw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (children != null) {
                for (int i = 0; i < children.size(); i++) {
                    ConfigItem c = children.get(i);
                    if (c.getType() != ConfigItem.SWITCH || !c.isSupported() || c.isLockedEnabled()) continue;
                    c.setEnable(next);
                    runAndRefreshLiveUi(c);
                }
                syncExpandableUi.run();
            } else {
                parentItem.setEnable(next);
                parentSw.setChecked(next, true);
            }
            if (next) {
                host.nativeChipController.onTeleVipItemEnabled(parentItem);
            } else {
                host.nativeChipController.refreshNativeChipStates();
            }
            host.updateHeaderRestartIndicator();
        });

        parentRow.setOnClickListener(v -> {
            boolean show = childrenContainer.getVisibility() != View.VISIBLE;
            if (show) {
                ensureChildrenBuilt.run();
            }
            setChildrenExpanded(childrenContainer, countBadge != null ? countBadge.chevron : null, show, true);
        });
        String parentTitle = Translator.get(parentItem.getKey());
        SettingsDeepLinkHooks.attachCopyLongClick(
                parentRow, host.context, parentItem.getKey(), parentTitle,
                msg -> host.showFloatingToast(msg, 2100L));
        SettingsDeepLinkHooks.attachCopyLongClick(
                parentSwHitZone, host.context, parentItem.getKey(), parentTitle,
                msg -> host.showFloatingToast(msg, 2100L));

        host.searchController.registerSearchEntry(parentItem.getKey(), parentRow, Translator.get(parentItem.getKey()), subtitle,
                null, host.searchController.collectChildrenSearchTerms(children));
        host.searchController.registerExpandableOpenRunner(parentItem.getKey(), animate -> {
            ensureChildrenBuilt.run();
            if (childrenContainer.getVisibility() != View.VISIBLE) {
                setChildrenExpanded(
                        childrenContainer, countBadge != null ? countBadge.chevron : null, true, animate);
            }
        });

        return wrapper;
    }

    private static String formatChildSubtitle(ConfigItem child, boolean childSupported, boolean childLockedOn) {
        String childSub = buildSubtitleText(child);
        if (!childSupported && child.getUnsupportedReasonKey() != null) {
            String reason = Translator.get(child.getUnsupportedReasonKey());
            childSub = (childSub != null && !childSub.isEmpty()) ? (childSub + "\n" + reason) : reason;
        } else if (childLockedOn && child.getLockedEnabledReasonKey() != null) {
            String reason = Translator.get(child.getLockedEnabledReasonKey());
            childSub = (childSub != null && !childSub.isEmpty()) ? (childSub + "\n" + reason) : reason;
        }
        return childSub;
    }

    private static final int TAG_EXPAND_ANIM = 0x5456_5421;

    private static void setChildrenExpanded(
            final LinearLayout container, final View chevron, final boolean expand, boolean animate) {
        Object prev = container.getTag(TAG_EXPAND_ANIM);
        if (prev instanceof ValueAnimator) {
            ((ValueAnimator) prev).cancel();
            container.setTag(TAG_EXPAND_ANIM, null);
        }
        boolean animOk = animate && isAnimatorsEnabled() && container.getParent() instanceof View;
        if (!animOk) {
            ViewGroup.LayoutParams lp = container.getLayoutParams();
            if (lp != null) {
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                container.setLayoutParams(lp);
            }
            container.setAlpha(1f);
            container.setVisibility(expand ? View.VISIBLE : View.GONE);
            if (chevron != null) {
                chevron.animate().cancel();
                chevron.setRotation(expand ? 180f : 0f);
            }
            return;
        }
        if (chevron != null) {
            chevron.animate().cancel();
            chevron.animate().rotation(expand ? 180f : 0f).setDuration(200).start();
        }
        View parent = (View) container.getParent();
        int widthSpec = View.MeasureSpec.makeMeasureSpec(
                Math.max(1, parent.getWidth()), View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);

        if (expand) {
            container.setVisibility(View.VISIBLE);
            container.measure(widthSpec, heightSpec);
            final int targetHeight = Math.max(1, container.getMeasuredHeight());
            ViewGroup.LayoutParams lp = container.getLayoutParams();
            if (lp != null) {
                lp.height = 1;
                container.setLayoutParams(lp);
            }
            container.setAlpha(0f);
            ValueAnimator anim = ValueAnimator.ofInt(1, targetHeight);
            anim.setDuration(220L);
            anim.setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f));
            anim.addUpdateListener(a -> {
                int h = (Integer) a.getAnimatedValue();
                ViewGroup.LayoutParams curLp = container.getLayoutParams();
                if (curLp != null) {
                    curLp.height = h;
                    container.setLayoutParams(curLp);
                }
                container.setAlpha(Math.min(1f, a.getAnimatedFraction() * 1.25f));
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (container.getTag(TAG_EXPAND_ANIM) == animation) {
                        container.setTag(TAG_EXPAND_ANIM, null);
                    }
                    ViewGroup.LayoutParams curLp = container.getLayoutParams();
                    if (curLp != null) {
                        curLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                        container.setLayoutParams(curLp);
                    }
                    container.setAlpha(1f);
                }
            });
            container.setTag(TAG_EXPAND_ANIM, anim);
            anim.start();
        } else {
            final int startHeight = container.getHeight();
            if (startHeight <= 0) {
                container.setVisibility(View.GONE);
                return;
            }
            ValueAnimator anim = ValueAnimator.ofInt(startHeight, 0);
            anim.setDuration(190L);
            anim.setInterpolator(new PathInterpolator(0.22f, 1f, 0.36f, 1f));
            anim.addUpdateListener(a -> {
                int h = (Integer) a.getAnimatedValue();
                ViewGroup.LayoutParams curLp = container.getLayoutParams();
                if (curLp != null) {
                    curLp.height = h;
                    container.setLayoutParams(curLp);
                }
                container.setAlpha(Math.max(0f, 1f - a.getAnimatedFraction() * 1.3f));
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (container.getTag(TAG_EXPAND_ANIM) == animation) {
                        container.setTag(TAG_EXPAND_ANIM, null);
                    }
                    container.setVisibility(View.GONE);
                    ViewGroup.LayoutParams curLp = container.getLayoutParams();
                    if (curLp != null) {
                        curLp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                        container.setLayoutParams(curLp);
                    }
                    container.setAlpha(1f);
                }
            });
            container.setTag(TAG_EXPAND_ANIM, anim);
            anim.start();
        }
    }

    private static boolean isAnimatorsEnabled() {
        try {
            return ValueAnimator.areAnimatorsEnabled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    static View buildInlinePickerContainer(
            SettingsActivity host,
            SettingsScreenSchema.RowSpec spec,
            ConfigItem item,
            UiDesign.Palette p,
            boolean hideTopDivider) {
        LinearLayout wrapper = createRowWrapper(host, p, hideTopDivider);
        LinearLayout row = createBaseRow(host, p);
        String key = item.getKey();
        String subtitle = buildSubtitleText(item);
        LinearLayout textCol = buildRowTextColumn(host, item, subtitle, p, 2f);

        final String[] options = new String[spec.pickerOptionKeys.size()];
        for (int i = 0; i < options.length; i++) {
            options[i] = Translator.get(spec.pickerOptionKeys.get(i));
        }
        int currentVal = item.getIntValue();
        if (currentVal < 0 || currentVal >= options.length) currentVal = 0;

        final boolean hasCustomPhoneDialog = spec.customPickerDialog;
        final java.util.function.IntFunction<String> resolvePillLabel = val -> {
            if (hasCustomPhoneDialog && val == HidePhone.MODE_CUSTOM) {
                String custom = HidePhone.getCustomPhone();
                return custom.isEmpty() ? options[val] : custom;
            }
            return options[val];
        };

        final UiDesign.ValuePillBadge pillBadge = UiDesign.createExpandableValuePill(
                host.context, p, resolvePillLabel.apply(currentVal), host.isRtl);
        assembleRowWithTrailing(host, row, textCol, pillBadge.root);
        wrapper.addView(row);

        final UiDesign.ExpandableOptionTray tray = new UiDesign.ExpandableOptionTray(
                host.context, options, currentVal, p, host.isRtl, pillBadge.chevron);
        wrapper.addView(tray, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (key != null) {
            host.rowUiSyncRunners.put(key, () -> {
                int v = item.getIntValue();
                if (v < 0 || v >= options.length) v = 0;
                pillBadge.label.setText(resolvePillLabel.apply(v));
                tray.setSelectedIndex(v);
            });
        }

        row.setOnClickListener(v -> tray.toggle());
        tray.setOnOptionSelectListener((which, commitAndCollapse) -> {
            if (hasCustomPhoneDialog && which == HidePhone.MODE_CUSTOM) {
                showCustomPhoneDialog(host, item, p, options, tray, pillBadge, resolvePillLabel, commitAndCollapse);
                return;
            }
            item.setIntValue(which);
            runAndRefreshLiveUi(item);
            pillBadge.label.setText(resolvePillLabel.apply(which));
            if (which > 0) {
                host.nativeChipController.onTeleVipItemEnabled(item);
            } else {
                host.nativeChipController.refreshNativeChipStates();
            }
            host.updateHeaderRestartIndicator();
            commitAndCollapse.run();
        });

        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, key, Translator.get(key),
                msg -> host.showFloatingToast(msg, 2100L));
        host.searchController.registerSearchEntry(key, row, Translator.get(key), subtitle, null, String.join(" ", options));
        return wrapper;
    }

    static View buildTextInputRowContainer(
            SettingsActivity host,
            SettingsScreenSchema.RowSpec spec,
            ConfigItem item,
            UiDesign.Palette p,
            boolean hideTopDivider) {
        LinearLayout wrapper = createRowWrapper(host, p, hideTopDivider);
        LinearLayout row = createBaseRow(host, p);
        String key = item.getKey();
        String subtitle = buildSubtitleText(item);
        LinearLayout textCol = buildRowTextColumn(host, item, subtitle, p, 2f);

        final String defaultLabel = spec.defaultBadgeKey != null
                ? Translator.get(spec.defaultBadgeKey)
                : Translator.get(Keys.BottomTabsDefault);

        TextView valTv = new TextView(host.context);
        valTv.setTextColor(p.tokens.accentText);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        valTv.setTypeface(AndroidHelpers.mediumTypeface());
        valTv.setSingleLine(true);
        valTv.setEllipsize(TextUtils.TruncateAt.END);
        valTv.setMaxWidth(host.dp(145));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(p.accentSoft);
        pill.setCornerRadius(host.dp(10));
        valTv.setBackground(pill);
        valTv.setPadding(host.dp(10), host.dp(4), host.dp(10), host.dp(4));

        final Runnable syncValueLabel = () -> {
            String cur = sanitizeTextInput(item.getStringValue(), spec.maxInputLength);
            valTv.setText(cur.isEmpty() ? defaultLabel : cur);
        };
        syncValueLabel.run();
        assembleRowWithTrailing(host, row, textCol, valTv);

        if (key != null) {
            host.rowUiSyncRunners.put(key, syncValueLabel);
        }

        row.setOnClickListener(v -> {
            String current = sanitizeTextInput(item.getStringValue(), spec.maxInputLength);
            String hint = spec.inputHintKey != null ? Translator.get(spec.inputHintKey) : "";
            EditText input = UiDialog.createEditText(host.context, hint, InputType.TYPE_CLASS_TEXT);
            if (spec.maxInputLength > 0) {
                input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(spec.maxInputLength)});
            }
            input.setText(current);
            input.setSelection(current.length());

            UiDialog.Builder dialogBuilder = new UiDialog.Builder(host.context)
                    .setTitle(Translator.get(key))
                    .setView(input)
                    .setPositiveButton(Translator.get(Keys.Done), () -> {
                        String raw = input.getText() != null ? input.getText().toString() : "";
                        String cleaned = sanitizeTextInput(raw, spec.maxInputLength);
                        item.setStringValue(cleaned);
                        syncValueLabel.run();
                        runAndRefreshLiveUi(item);
                        if (!cleaned.isEmpty()) {
                            host.nativeChipController.onTeleVipItemEnabled(item);
                        } else {
                            host.nativeChipController.refreshNativeChipStates();
                        }
                        host.updateHeaderRestartIndicator();
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null);
            if (!current.isEmpty()) {
                dialogBuilder.setNeutralButton(Translator.get(Keys.ClearAction), () -> {
                    item.setStringValue("");
                    syncValueLabel.run();
                    runAndRefreshLiveUi(item);
                    host.nativeChipController.refreshNativeChipStates();
                    host.updateHeaderRestartIndicator();
                });
            }
            dialogBuilder.show();
        });

        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, key, Translator.get(key),
                msg -> host.showFloatingToast(msg, 2100L));
        wrapper.addView(row);
        String hintTerms = spec.inputHintKey != null ? Translator.get(spec.inputHintKey) : null;
        host.searchController.registerSearchEntry(key, row, Translator.get(key), subtitle, null, hintTerms);
        return wrapper;
    }

    private static String sanitizeTextInput(String raw, int maxLen) {
        if (raw == null) return "";
        String cleaned = raw.replace('\r', ' ').replace('\n', ' ').trim();
        if (maxLen > 0 && cleaned.length() > maxLen) {
            int cut = maxLen;
            if (Character.isLowSurrogate(cleaned.charAt(cut))
                    && Character.isHighSurrogate(cleaned.charAt(cut - 1))) {
                cut--;
            }
            cleaned = cleaned.substring(0, cut).trim();
        }
        return cleaned;
    }

    static View buildSheetRowContainer(
            SettingsActivity host,
            SettingsScreenSchema.RowSpec spec,
            ConfigItem item,
            UiDesign.Palette p,
            boolean hideTopDivider) {
        LinearLayout wrapper = createRowWrapper(host, p, hideTopDivider);
        LinearLayout row = createBaseRow(host, p);
        String key = spec.key;
        boolean supported = spec == null || SettingsScreenSchema.isSupported(spec.supportCondition);
        String reason = (!supported && spec.unsupportedReasonKey != null)
                ? Translator.get(spec.unsupportedReasonKey)
                : null;
        String subtitle = buildSubtitleText(key, item);
        if (reason != null && !reason.isEmpty()) {
            subtitle = (subtitle != null && !subtitle.isEmpty()) ? (subtitle + "\n" + reason) : reason;
        }
        LinearLayout textCol = buildRowTextColumn(host, key, supported ? item : null, subtitle, p, 2f);

        TextView valTv = new TextView(host.context);
        valTv.setTextColor(p.tokens.accentText);
        valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        valTv.setTypeface(AndroidHelpers.mediumTypeface());
        valTv.setSingleLine(true);
        valTv.setEllipsize(TextUtils.TruncateAt.END);
        valTv.setMaxWidth(host.dp(145));
        GradientDrawable pill = new GradientDrawable();
        pill.setColor(p.accentSoft);
        pill.setCornerRadius(host.dp(10));
        valTv.setBackground(pill);
        valTv.setPadding(host.dp(10), host.dp(4), host.dp(10), host.dp(4));
        valTv.setText(supported
                ? SettingsSheetRouter.resolveSummaryLabel(host.context, key)
                : Translator.get(Keys.SettingUnavailable));

        assembleRowWithTrailing(host, row, textCol, valTv);

        final Runnable openSheetRunner;
        if (!supported) {
            row.setAlpha(0.45f);
            row.setEnabled(false);
            row.setClickable(false);
            row.setBackground(null);
            final String toastMsg = (reason != null && !reason.isEmpty())
                    ? reason
                    : Translator.get(Keys.SettingUnavailable);
            openSheetRunner = () -> host.showFloatingToast(toastMsg, 2400L);
        } else {
            final Runnable syncSheetLabel = () ->
                    valTv.setText(SettingsSheetRouter.resolveSummaryLabel(host.context, key));
            if (key != null) {
                host.rowUiSyncRunners.put(key, syncSheetLabel);
            }

            openSheetRunner = () -> SettingsSheetRouter.openSheet(
                    host.context, key, item, p, new SettingsSheetRouter.HostCallbacks() {
                        @Override public void onLabelChanged(String newLabel) { valTv.setText(newLabel); }
                        @Override public void onRestartStateChanged() { host.updateHeaderRestartIndicator(); }
                        @Override public void onRebuildRequested() {
                            ConfigManager.load();
                            host.rebuildUi();
                        }
                        @Override public void onDesignChanged() { host.onDesignChanged(); }
                        @Override public void onShowToast(String message, long durationMs) {
                            host.showFloatingToast(message, durationMs);
                        }
                        @Override public void onNativeItemEnabled(ConfigItem target) {
                            host.nativeChipController.onTeleVipItemEnabled(target);
                        }
                        @Override public void onRefreshNativeChips() {
                            host.nativeChipController.refreshNativeChipStates();
                        }
                    });
            row.setOnClickListener(v -> openSheetRunner.run());
        }
        host.searchController.registerSheetOpenRunner(key, openSheetRunner);

        SettingsDeepLinkHooks.attachCopyLongClick(
                row, host.context, key, Translator.get(key),
                msg -> host.showFloatingToast(msg, 2100L));
        wrapper.addView(row);
        host.searchController.registerSearchEntry(key, row, Translator.get(key), subtitle, null, null);
        return wrapper;
    }

    private static LinearLayout createRowWrapper(SettingsActivity host, UiDesign.Palette p, boolean hideTopDivider) {
        LinearLayout wrapper = new LinearLayout(host.context);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        if (!hideTopDivider) {
            wrapper.addView(host.createHairlineDivider(p));
        }
        return wrapper;
    }

    private static LinearLayout createBaseRow(SettingsActivity host, UiDesign.Palette p) {
        LinearLayout row = new LinearLayout(host.context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(host.dp(16), host.dp(13), host.dp(16), host.dp(13));
        row.setMinimumHeight(host.dp(52));
        row.setBackground(UiDesign.createRowRipple(p.ripple));
        return row;
    }

    private static LinearLayout buildRowTextColumn(
            SettingsActivity host, ConfigItem item, String subtitle, UiDesign.Palette p, float subTopMarginDp) {
        return buildRowTextColumn(host, item.getKey(), item, subtitle, p, subTopMarginDp);
    }

    private static LinearLayout buildRowTextColumn(
            SettingsActivity host,
            String key,
            ConfigItem item,
            String subtitle,
            UiDesign.Palette p,
            float subTopMarginDp) {
        LinearLayout textCol = new LinearLayout(host.context);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(host.context);
        titleTv.setText(Translator.get(key));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        if (subtitle != null && !subtitle.isEmpty()) {
            TextView subTv = new TextView(host.context);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            subTv.setLineSpacing(host.dp(2f), 1.0f);
            subTv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = host.dp(subTopMarginDp);
            textCol.addView(subTv, subLp);
        }
        if (item != null && item.isRestartRequired()) {
            attachRestartRequiredBadge(host, textCol, p);
        }
        if (item != null && item.hasNativeEquivalent()) {
            host.nativeChipController.attachNativeHintChip(textCol, item, item.getNativeTarget(), p);
        }
        return textCol;
    }

    private static void assembleRowWithTrailing(
            SettingsActivity host, LinearLayout row, LinearLayout textCol, View trailingView) {
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (host.isRtl) {
            LinearLayout.LayoutParams valLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            valLp.rightMargin = host.dp(12);
            row.addView(trailingView, valLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = host.dp(12);
            row.addView(textCol, textLp);
            row.addView(trailingView);
        }
    }

    private static void showCustomPhoneDialog(
            SettingsActivity host,
            ConfigItem item,
            UiDesign.Palette p,
            String[] options,
            UiDesign.ExpandableOptionTray tray,
            UiDesign.ValuePillBadge pillBadge,
            java.util.function.IntFunction<String> resolvePillLabel,
            Runnable commitAndCollapse) {
        int prevIdx = item.getIntValue();
        final int prevMode = (prevIdx >= 0 && prevIdx < options.length) ? prevIdx : 0;
        final boolean[] committed = {false};

        EditText input = UiDialog.createEditText(
                host.context,
                Translator.get(Keys.HidePhoneCustomHint),
                InputType.TYPE_CLASS_TEXT);
        String savedPhone = HidePhone.getCustomPhone();
        String initialPhone = !TextUtils.isEmpty(savedPhone)
                ? savedPhone
                : HidePhone.generateRandomFakePhone();
        input.setText(initialPhone);
        input.setSelection(initialPhone.length());

        TextView randomBtn = new TextView(host.context);
        randomBtn.setText(Translator.get(Keys.HidePhoneCustomRandomBtn));
        randomBtn.setTextColor(p.tokens.accentText);
        randomBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        randomBtn.setTypeface(AndroidHelpers.mediumTypeface());
        randomBtn.setGravity(Gravity.CENTER);
        randomBtn.setSingleLine(true);
        randomBtn.setPadding(host.dp(13), host.dp(11), host.dp(13), host.dp(11));
        float pillR = host.dp(p.usesFloatingChrome ? 14f : 10f);
        GradientDrawable rndBg = new GradientDrawable();
        rndBg.setColor(p.accentSoft);
        rndBg.setCornerRadius(pillR);
        randomBtn.setBackground(rndBg);
        randomBtn.setForeground(UiDesign.createPillRippleOverlay(p.ripple, pillR));
        UiDesign.attachPressScale(randomBtn);
        randomBtn.setOnClickListener(btn -> {
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            String nextPhone = HidePhone.generateRandomFakePhone();
            input.setText(nextPhone);
            input.setSelection(nextPhone.length());
        });

        LinearLayout inputRow = new LinearLayout(host.context);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams rndLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (host.isRtl) {
            rndLp.rightMargin = host.dp(8);
            inputRow.addView(randomBtn, rndLp);
            inputRow.addView(input, etLp);
        } else {
            etLp.rightMargin = host.dp(8);
            inputRow.addView(input, etLp);
            inputRow.addView(randomBtn, rndLp);
        }

        Dialog customDialog = new UiDialog.Builder(host.context)
                .setTitle(Translator.get(Keys.HidePhoneCustomTitle))
                .setView(inputRow)
                .setPositiveButton(Translator.get(Keys.Done), () -> {
                    committed[0] = true;
                    String cleaned = HidePhone.sanitizeCustomPhone(
                            input.getText() != null ? input.getText().toString() : "");
                    HidePhone.setCustomPhone(cleaned);
                    item.setIntValue(HidePhone.MODE_CUSTOM);
                    runAndRefreshLiveUi(item);
                    pillBadge.label.setText(resolvePillLabel.apply(HidePhone.MODE_CUSTOM));
                    host.nativeChipController.onTeleVipItemEnabled(item);
                    host.updateHeaderRestartIndicator();
                    commitAndCollapse.run();
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
        if (customDialog != null) {
            customDialog.setOnDismissListener(d -> {
                if (!committed[0]) {
                    tray.setSelectedIndex(prevMode);
                }
            });
        }
    }

    static TextView buildFootnoteView(SettingsActivity host, String footnoteKey, UiDesign.Palette p) {
        TextView tv = new TextView(host.context);
        tv.setText(Translator.get(footnoteKey));
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setLineSpacing(host.dp(2f), 1.0f);
        tv.setGravity(host.isRtl ? Gravity.RIGHT : Gravity.LEFT);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        tv.setPadding(host.dp(4), host.dp(4), host.dp(4), host.dp(4));
        tv.setBackground(UiDesign.createPillRippleOverlay(p.ripple, host.dp(8)));
        tv.setMaxLines(2);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        final boolean[] expanded = {false};
        tv.setOnClickListener(v -> {
            expanded[0] = !expanded[0];
            if (expanded[0]) {
                tv.setMaxLines(Integer.MAX_VALUE);
                tv.setEllipsize(null);
            } else {
                tv.setMaxLines(2);
                tv.setEllipsize(TextUtils.TruncateAt.END);
            }
        });
        return tv;
    }

    private static void attachRestartRequiredBadge(SettingsActivity host, LinearLayout textCol, UiDesign.Palette p) {
        UiDesign.InlineBadge badge = UiDesign.createInlineBadge(
                host.context,
                UiVectorIcons.restartIcon(p.restartBadgeText),
                Translator.get(Keys.RestartRequired),
                host.isRtl);
        badge.applyColors(p.restartBadgeBg, p.restartBadgeBorder, p.restartBadgeText);

        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        badgeLp.topMargin = host.dp(6f);
        badgeLp.gravity = host.isRtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(badge.root, badgeLp);
    }

    private static void runAndRefreshLiveUi(ConfigItem item) {
        if (item == null) return;
        item.run();
        ConfigManager.refreshLiveUiForKey(item.getKey());
    }

    static String buildSubtitleText(ConfigItem item) {
        return item != null ? buildSubtitleText(item.getKey(), item) : null;
    }

    static String buildSubtitleText(String key, ConfigItem item) {
        String desc = Translator.getOrDefault(key + "Desc", null);
        if ((desc == null || desc.isEmpty()) && item != null) {
            desc = item.getValue();
        }
        return desc;
    }
}
