package com.magiii.televipnext.settings.about;

import android.app.Activity;
import android.app.Dialog;
import android.content.pm.PackageInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.telegram.clients.ClientManager;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.JsonAssetReader;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.settings.NativeFeatureNavigator;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.settings.SettingsDeepLinkHooks;

import java.util.function.Consumer;

/**
 * Shared card/row renderers, monogram orb drawables, URL opener, and metadata resolvers
 * extracted from {@link CreditsSheet} and reused by {@link ContributorsSheet},
 * {@link SupportedClientsSheet}, and {@link BugReportSheet}.
 */
final class CreditsItemRenderer {

    private static final int[] AUTO_AVATAR_COLORS = new int[]{
            0xFF2A85FF, 0xFF34C759, 0xFFAF52DE, 0xFFFF9F0A,
            0xFF5856D6, 0xFFFF375F, 0xFF0EA5E9, 0xFF14B8A6
    };

    @FunctionalInterface
    interface SwitchToggleListener {
        void onToggle(boolean checked);
    }

    private CreditsItemRenderer() {}

    static LinearLayout createOptionsCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            int badgeColor,
            int iconType,
            String titleKey) {
        final boolean rtl = Translator.isRtl();
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
        card.setClipToOutline(true);

        LinearLayout headerRow = new LinearLayout(activity);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        headerRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        headerRow.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10));

        ImageView badge = new ImageView(activity);
        badge.setImageDrawable(UiDesign.badgeDrawable(
                p, badgeColor, UiSheetComponents.dp(activity, 7), iconType, ContrastGuard.bestOnColor(badgeColor)));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 24), UiSheetComponents.dp(activity, 24));

        TextView headerTv = new TextView(activity);
        headerTv.setText(Translator.get(titleKey));
        headerTv.setTextColor(p.tokens.accentText);
        headerTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        headerTv.setTypeface(mediumTf);
        headerTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        headerTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        if (rtl) {
            badgeLp.leftMargin = UiSheetComponents.dp(activity, 10);
            headerRow.addView(headerTv);
            headerRow.addView(badge, badgeLp);
        } else {
            badgeLp.rightMargin = UiSheetComponents.dp(activity, 10);
            headerRow.addView(badge, badgeLp);
            headerRow.addView(headerTv);
        }
        card.addView(headerRow);
        return card;
    }

    static View createSwitchRow(
            Activity activity,
            UiDesign.Palette p,
            UiOptionSpec opt,
            boolean initialChecked,
            SwitchToggleListener onToggle,
            Consumer<String> toastSink) {
        return createSwitchRow(activity, p, opt, initialChecked, null, onToggle, toastSink);
    }

    static View createSwitchRow(
            Activity activity,
            UiDesign.Palette p,
            UiOptionSpec opt,
            boolean initialChecked,
            String overrideDesc,
            SwitchToggleListener onToggle,
            Consumer<String> toastSink) {
        final boolean rtl = Translator.isRtl();
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 12));
        row.setMinimumHeight(UiSheetComponents.dp(activity, 52));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(opt.titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        TextView subTv = new TextView(activity);
        subTv.setText(!TextUtils.isEmpty(overrideDesc) ? overrideDesc : Translator.get(opt.descKey));
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subTv.setLineSpacing(UiSheetComponents.dp(activity, 2), 1.0f);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = UiSheetComponents.dp(activity, 2);
        textCol.addView(subTv, subLp);

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, initialChecked, p);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
        if (rtl) {
            swLp.rightMargin = UiSheetComponents.dp(activity, 14);
            row.addView(sw, swLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = UiSheetComponents.dp(activity, 14);
            row.addView(textCol, textLp);
            row.addView(sw, swLp);
        }

        Runnable toggle = () -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onToggle != null) onToggle.onToggle(next);
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());
        SettingsDeepLinkHooks.attachCopyOptionLongClick(
                row, activity, Keys.Credits, opt.id, Translator.get(opt.titleKey), toastSink);
        return row;
    }

    static List<JSONObject> collectSpecialThanks(JSONArray arr) {
        List<JSONObject> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item != null) {
                out.add(item);
            }
        }
        return out;
    }

    static void populateContributorsEntrySlot(
            FrameLayout slot,
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            List<ContributorsRepository.Contributor> ghContributors,
            Map<String, JSONObject> contributorMeta,
            List<JSONObject> specialThanks,
            boolean loading) {
        slot.removeAllViews();
        slot.addView(buildContributorsEntryCard(
                activity, sheet, p, mediumTf, boldTf, ghContributors, contributorMeta, specialThanks, loading));
    }

    private static View buildContributorsEntryCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            List<ContributorsRepository.Contributor> ghContributors,
            Map<String, JSONObject> contributorMeta,
            List<JSONObject> specialThanks,
            boolean loading) {

        final boolean rtl = Translator.isRtl();
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 13),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 13));
        card.setMinimumHeight(UiSheetComponents.dp(activity, 58));
        float cardR = UiSheetComponents.dp(activity, p.cardRadiusDp);
        card.setBackground(UiDesign.createCardDrawable(p, cardR));
        card.setForeground(UiDesign.createPillRippleOverlay(p.ripple, cardR));
        card.setClipToOutline(true);

        List<String> avNames = new ArrayList<>(4);
        List<String> avHandles = new ArrayList<>(4);
        List<Integer> avColors = new ArrayList<>(4);
        for (ContributorsRepository.Contributor c : ghContributors) {
            if (avNames.size() >= 4) break;
            avNames.add(c.login);
            avHandles.add("");
            avColors.add(resolveAvatarColor(null, c.login, p.accentBlue));
        }
        for (JSONObject item : specialThanks) {
            if (avNames.size() >= 4) break;
            String name = resolveLocalized(item, "nameKey", "name", "");
            String handle = item.optString("handle", "");
            avNames.add(name);
            avHandles.add(handle);
            avColors.add(resolveAvatarColor(item, name, p.accentBlue));
        }

        int shown = avNames.size();
        FrameLayout avatarStack = null;
        LinearLayout.LayoutParams stackLp = null;
        if (shown > 0) {
            int avSize = UiSheetComponents.dp(activity, 26);
            int step = UiSheetComponents.dp(activity, 18);
            int stackW = avSize + (shown - 1) * step;
            avatarStack = new FrameLayout(activity);
            int ringColor = ContrastGuard.compositeOver(p.cardFillTop, p.baseBg);
            int strokePx = Math.max(1, UiSheetComponents.dp(activity, 1.5f));
            for (int i = 0; i < shown; i++) {
                int bg = avColors.get(i);
                TextView av = new TextView(activity);
                av.setText(extractInitial(avNames.get(i), avHandles.get(i)));
                av.setTextColor(ContrastGuard.bestOnColor(bg));
                av.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                av.setTypeface(boldTf);
                av.setGravity(Gravity.CENTER);
                GradientDrawable circle = new GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        new int[]{bg, darken(bg, 0.82f)});
                circle.setShape(GradientDrawable.OVAL);
                circle.setStroke(strokePx, ringColor);
                av.setBackground(circle);

                FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(avSize, avSize);
                int visualIdx = rtl ? (shown - 1 - i) : i;
                flp.leftMargin = visualIdx * step;
                avatarStack.addView(av, flp);
            }
            stackLp = new LinearLayout.LayoutParams(stackW, avSize);
        }

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(Keys.CreditsContributors));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        String subtitle = !specialThanks.isEmpty()
                ? (Translator.get(Keys.CreditsContributors) + " \u00b7 " + Translator.get(Keys.CreditsSpecialThanks))
                : "GitHub";
        TextView subTv = new TextView(activity);
        subTv.setText(subtitle);
        subTv.setTextColor(p.textSecondary);
        subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subTv.setMaxLines(1);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = UiSheetComponents.dp(activity, 2);
        textCol.addView(subTv, subLp);

        int totalCount = ghContributors.size() + specialThanks.size();
        TextView countPill = new TextView(activity);
        countPill.setText((ghContributors.isEmpty() && loading) ? "..." : String.valueOf(totalCount));
        countPill.setTextColor(p.tokens.accentText);
        countPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        countPill.setTypeface(mediumTf);
        countPill.setSingleLine(true);
        countPill.setPadding(
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 4),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 4));
        GradientDrawable countBg = new GradientDrawable();
        countBg.setColor(p.accentSoft);
        countBg.setCornerRadius(UiSheetComponents.dp(activity, 10));
        countPill.setBackground(countBg);

        ImageView chev = new ImageView(activity);
        chev.setImageDrawable(UiVectorIcons.chevronRight(p.textMuted, rtl));
        LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 16));

        LinearLayout endGroup = new LinearLayout(activity);
        endGroup.setOrientation(LinearLayout.HORIZONTAL);
        endGroup.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        endGroup.setGravity(Gravity.CENTER_VERTICAL);
        if (rtl) {
            chevLp.rightMargin = UiSheetComponents.dp(activity, 6);
            endGroup.addView(chev, chevLp);
            endGroup.addView(countPill);
        } else {
            chevLp.leftMargin = UiSheetComponents.dp(activity, 6);
            endGroup.addView(countPill);
            endGroup.addView(chev, chevLp);
        }

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams endLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            endLp.rightMargin = UiSheetComponents.dp(activity, 10);
            card.addView(endGroup, endLp);
            card.addView(textCol, textLp);
            if (avatarStack != null) {
                stackLp.leftMargin = UiSheetComponents.dp(activity, 12);
                card.addView(avatarStack, stackLp);
            }
        } else {
            if (avatarStack != null) {
                stackLp.rightMargin = UiSheetComponents.dp(activity, 12);
                card.addView(avatarStack, stackLp);
            }
            textLp.rightMargin = UiSheetComponents.dp(activity, 10);
            card.addView(textCol, textLp);
            card.addView(endGroup, endLp);
        }

        card.setOnClickListener(v -> ContributorsSheet.pushInto(
                activity, sheet, p, mediumTf, boldTf, contributorMeta, specialThanks));
        SettingsDeepLinkHooks.attachCopyOptionLongClick(
                card, activity, Keys.Credits, CreditsSheet.OPT_CONTRIBUTORS.id,
                Translator.get(CreditsSheet.OPT_CONTRIBUTORS.titleKey), sheet::showToast);
        UiDesign.attachPressScale(card);
        return card;
    }

    static LinearLayout buildSectionCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            JSONObject sec,
            Dialog dialog,
            UiBottomSheet sheet) {

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
        card.setClipToOutline(true);

        String title = resolveLocalized(sec, "titleKey", "title", "");
        int badgeColor = parseColorSafe(sec.optString("badgeColor", ""), p.accentBlue);
        int iconType = resolveIconType(sec.optString("icon", ""));
        card.addView(UiSheetComponents.createSectionHeaderRow(activity, p, mediumTf, title, badgeColor, iconType));

        JSONArray items = sec.optJSONArray("items");
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item == null) continue;
                card.addView(UiSheetComponents.createDivider(activity, p));
                JSONArray children = item.optJSONArray("children");
                if (children != null && children.length() > 0) {
                    card.addView(buildExpandableItemGroup(activity, p, mediumTf, boldTf, item, children, dialog, sheet));
                } else {
                    View row = buildItemRow(activity, p, mediumTf, boldTf, item, dialog);
                    String nameKey = item.optString("nameKey", "");
                    if (!nameKey.isEmpty() && sheet != null) {
                        String itemLabel = resolveLocalized(item, "nameKey", "name", "");
                        UiOptionSpec opt = resolveSectionOptionSpec(nameKey);
                        sheet.bindOption(row, opt != null ? opt.id : nameKey, itemLabel);
                    }
                    card.addView(row);
                }
            }
        }
        return card;
    }

    private static View buildExpandableItemGroup(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            JSONObject item,
            JSONArray children,
            Dialog dialog,
            UiBottomSheet sheet) {
        final boolean rtl = Translator.isRtl();
        String name = resolveLocalized(item, "nameKey", "name", "");
        String role = resolveItemRole(item);
        String iconName = item.optString("icon", "");
        int avatarBg = resolveAvatarColor(item, name, p.accentBlue);

        LinearLayout wrapper = new LinearLayout(activity);
        wrapper.setOrientation(LinearLayout.VERTICAL);

        LinearLayout parentRow = new LinearLayout(activity);
        parentRow.setOrientation(LinearLayout.HORIZONTAL);
        parentRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        parentRow.setGravity(Gravity.CENTER_VERTICAL);
        parentRow.setPadding(
                UiSheetComponents.dp(activity, rtl ? 14 : 16),
                UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, rtl ? 16 : 14),
                UiSheetComponents.dp(activity, 11));
        parentRow.setBackground(UiDesign.createRowRipple(p.ripple));

        ImageView iv = new ImageView(activity);
        iv.setImageDrawable(UiDesign.badgeDrawable(
                p, avatarBg, UiSheetComponents.dp(activity, 10), resolveIconType(iconName), ContrastGuard.bestOnColor(avatarBg)));
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 34), UiSheetComponents.dp(activity, 34));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout nameLine = new LinearLayout(activity);
        nameLine.setOrientation(LinearLayout.HORIZONTAL);
        nameLine.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        nameLine.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(activity);
        nameTv.setText(name);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        nameTv.setTypeface(mediumTf);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);

        final UiDesign.ValuePillBadge countBadge = UiDesign.createCompactExpandableCountPill(
                activity, p, String.valueOf(children.length()), rtl);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            badgeLp.rightMargin = UiSheetComponents.dp(activity, 8);
            nameLine.addView(countBadge.root, badgeLp);
            nameLine.addView(nameTv, nameLp);
        } else {
            badgeLp.leftMargin = UiSheetComponents.dp(activity, 8);
            nameLine.addView(nameTv, nameLp);
            nameLine.addView(countBadge.root, badgeLp);
        }
        LinearLayout.LayoutParams nameLineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLineLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(nameLine, nameLineLp);

        if (!role.isEmpty()) {
            TextView roleTv = new TextView(activity);
            roleTv.setText(role);
            roleTv.setTextColor(p.textSecondary);
            roleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            roleTv.setLineSpacing(UiSheetComponents.dp(activity, 2), 1.0f);
            roleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            roleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.topMargin = UiSheetComponents.dp(activity, 2);
            textCol.addView(roleTv, rLp);
        }

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            rowAddReversed(parentRow, textCol, colLp, iv, avLp, UiSheetComponents.dp(activity, 12));
        } else {
            avLp.rightMargin = UiSheetComponents.dp(activity, 12);
            parentRow.addView(iv, avLp);
            parentRow.addView(textCol, colLp);
        }

        final boolean[] expanded = new boolean[]{false};
        final LinearLayout childrenContainer = new LinearLayout(activity);
        childrenContainer.setOrientation(LinearLayout.VERTICAL);
        childrenContainer.setVisibility(View.GONE);
        countBadge.chevron.setRotation(0f);

        for (int i = 0; i < children.length(); i++) {
            JSONObject child = children.optJSONObject(i);
            if (child == null) continue;
            childrenContainer.addView(UiSheetComponents.createDivider(activity, p, 32));
            View childRow = buildItemRow(activity, p, mediumTf, boldTf, child, dialog, true, true);
            String childNameKey = child.optString("nameKey", "");
            if (!childNameKey.isEmpty() && sheet != null) {
                String childLabel = resolveLocalized(child, "nameKey", "name", "");
                UiOptionSpec childOpt = resolveSectionOptionSpec(childNameKey);
                sheet.bindOption(childRow, childOpt != null ? childOpt.id : childNameKey, childLabel);
            }
            childrenContainer.addView(childRow);
        }

        Runnable expandNow = () -> {
            if (!expanded[0]) {
                expanded[0] = true;
                childrenContainer.setVisibility(View.VISIBLE);
                countBadge.chevron.setRotation(180f);
            }
        };
        UiSheetComponents.setRevealRunner(childrenContainer, expandNow);

        parentRow.setOnClickListener(v -> {
            expanded[0] = !expanded[0];
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            childrenContainer.setVisibility(expanded[0] ? View.VISIBLE : View.GONE);
            countBadge.chevron.animate()
                    .rotation(expanded[0] ? 180f : 0f)
                    .setDuration(180)
                    .start();
        });

        String nameKey = item.optString("nameKey", "");
        if (!nameKey.isEmpty() && sheet != null) {
            UiOptionSpec opt = resolveSectionOptionSpec(nameKey);
            sheet.bindOption(parentRow, opt != null ? opt.id : nameKey, name);
        }

        wrapper.addView(parentRow);
        wrapper.addView(childrenContainer);
        return wrapper;
    }

    private static void rowAddReversed(
            LinearLayout row,
            View textCol,
            LinearLayout.LayoutParams colLp,
            View avatarView,
            LinearLayout.LayoutParams avLp,
            int avatarMarginLeft) {
        row.addView(textCol, colLp);
        avLp.leftMargin = avatarMarginLeft;
        row.addView(avatarView, avLp);
    }

    private static UiOptionSpec resolveSectionOptionSpec(String nameKey) {
        if (Keys.CreditsTelegramCommunity.equals(nameKey)) return CreditsSheet.OPT_COMMUNITY;
        if (Keys.DeveloperChannel.equals(nameKey)) return CreditsSheet.OPT_CHANNEL;
        if (Keys.CreditsChatGroup.equals(nameKey)) return CreditsSheet.OPT_CHAT;
        if (Keys.CreditsAssetsChannel.equals(nameKey)) return CreditsSheet.OPT_ASSETS;
        if (Keys.CreditsSourceCode.equals(nameKey)) return CreditsSheet.OPT_SOURCE_CODE;
        return null;
    }

    static View buildItemRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            JSONObject item,
            Dialog dialog) {
        return buildItemRow(activity, p, mediumTf, boldTf, item, dialog, true, false);
    }

    static View buildItemRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            JSONObject item,
            Dialog dialog,
            boolean interactive) {
        return buildItemRow(activity, p, mediumTf, boldTf, item, dialog, interactive, false);
    }

    static View buildItemRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            JSONObject item,
            Dialog dialog,
            boolean interactive,
            boolean indented) {

        String name = resolveLocalized(item, "nameKey", "name", "");
        String handle = interactive ? item.optString("handle", "") : "";
        String role = resolveItemRole(item);
        String url = interactive ? item.optString("url", "") : "";
        String iconName = item.optString("icon", "");
        int avatarBg = resolveAvatarColor(item, name, p.accentBlue);
        boolean clickable = interactive && !url.isEmpty();

        final boolean rtl = Translator.isRtl();
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int startPad = indented ? 30 : 16;
        int endPad = 14;
        row.setPadding(
                UiSheetComponents.dp(activity, rtl ? endPad : startPad),
                UiSheetComponents.dp(activity, indented ? 10 : 11),
                UiSheetComponents.dp(activity, rtl ? startPad : endPad),
                UiSheetComponents.dp(activity, indented ? 10 : 11));
        if (clickable) {
            row.setBackground(UiDesign.createRowRipple(p.ripple));
        } else {
            row.setClickable(false);
            row.setFocusable(false);
        }

        int avatarSize = indented ? 30 : 34;
        int badgeCorner = indented ? 9 : 10;
        View avatarView;
        if (!iconName.isEmpty()) {
            ImageView iv = new ImageView(activity);
            iv.setImageDrawable(UiDesign.badgeDrawable(
                    p, avatarBg, UiSheetComponents.dp(activity, badgeCorner), resolveIconType(iconName), ContrastGuard.bestOnColor(avatarBg)));
            avatarView = iv;
        } else {
            TextView mono = new TextView(activity);
            mono.setText(extractInitial(name, handle));
            mono.setTextColor(monogramTextColor(p, avatarBg));
            mono.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            mono.setTypeface(boldTf);
            mono.setGravity(Gravity.CENTER);
            mono.setBackground(createMonogramOrbDrawable(p, avatarBg));
            avatarView = mono;
        }
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, avatarSize), UiSheetComponents.dp(activity, avatarSize));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout nameLine = new LinearLayout(activity);
        nameLine.setOrientation(LinearLayout.HORIZONTAL);
        nameLine.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        nameLine.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(activity);
        nameTv.setText(name);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        nameTv.setTypeface(mediumTf);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);

        TextView handleTv = null;
        LinearLayout.LayoutParams hLp = null;
        if (!handle.isEmpty()) {
            handleTv = new TextView(activity);
            handleTv.setText(handle);
            handleTv.setTextColor(p.tokens.accentText);
            handleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            handleTv.setTypeface(mediumTf);
            handleTv.setSingleLine(true);
            handleTv.setEllipsize(TextUtils.TruncateAt.END);
            handleTv.setMaxWidth(UiSheetComponents.dp(activity, 170));
            handleTv.setPadding(
                    UiSheetComponents.dp(activity, 7),
                    UiSheetComponents.dp(activity, 2),
                    UiSheetComponents.dp(activity, 7),
                    UiSheetComponents.dp(activity, 2));
            GradientDrawable hBg = new GradientDrawable();
            hBg.setCornerRadius(UiSheetComponents.dp(activity, 8));
            hBg.setColor(p.accentSoft);
            handleTv.setBackground(hBg);
            hLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (rtl) {
            if (handleTv != null) {
                hLp.rightMargin = UiSheetComponents.dp(activity, 8);
                nameLine.addView(handleTv, hLp);
            }
            nameLine.addView(nameTv, nameLp);
        } else {
            nameLine.addView(nameTv, nameLp);
            if (handleTv != null) {
                hLp.leftMargin = UiSheetComponents.dp(activity, 8);
                nameLine.addView(handleTv, hLp);
            }
        }
        LinearLayout.LayoutParams nameLineLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameLineLp.gravity = rtl ? Gravity.RIGHT : Gravity.LEFT;
        textCol.addView(nameLine, nameLineLp);

        if (!role.isEmpty()) {
            TextView roleTv = new TextView(activity);
            roleTv.setText(role);
            roleTv.setTextColor(p.textSecondary);
            roleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            roleTv.setLineSpacing(UiSheetComponents.dp(activity, 2), 1.0f);
            roleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            roleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.topMargin = UiSheetComponents.dp(activity, 2);
            textCol.addView(roleTv, rLp);
        }

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ImageView chev = null;
        if (clickable) {
            chev = new ImageView(activity);
            chev.setImageDrawable(UiVectorIcons.chevronRight(p.textMuted, rtl));
            row.setOnClickListener(v -> {
                if (dialog != null) dialog.dismiss();
                NativeFeatureNavigator.openUrl(activity, url);
            });
        }

        if (rtl) {
            if (chev != null) {
                LinearLayout.LayoutParams chevLp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 18), UiSheetComponents.dp(activity, 18));
                chevLp.rightMargin = UiSheetComponents.dp(activity, 8);
                row.addView(chev, chevLp);
            }
            row.addView(textCol, colLp);
            avLp.leftMargin = UiSheetComponents.dp(activity, 12);
            row.addView(avatarView, avLp);
        } else {
            avLp.rightMargin = UiSheetComponents.dp(activity, 12);
            row.addView(avatarView, avLp);
            if (chev != null) {
                colLp.rightMargin = UiSheetComponents.dp(activity, 8);
            }
            row.addView(textCol, colLp);
            if (chev != null) {
                row.addView(chev, new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 18), UiSheetComponents.dp(activity, 18)));
            }
        }

        return row;
    }

    static JSONObject loadCreditsData() {
        JSONObject obj = JsonAssetReader.readObject("assets/credits.json");
        return obj != null ? obj : new JSONObject();
    }

    static String resolveItemRole(JSONObject item) {
        if (item == null) return "";
        String baseRole = resolveLocalized(item, "roleKey", "role", "");
        StringBuilder langSb = new StringBuilder();
        String singleLang = item.optString("lang", "");
        if (!TextUtils.isEmpty(singleLang)) {
            langSb.append(Translator.getLanguageDisplayName(singleLang));
        }
        JSONArray langs = item.optJSONArray("langs");
        if (langs != null) {
            for (int i = 0; i < langs.length(); i++) {
                String code = langs.optString(i, "");
                if (TextUtils.isEmpty(code)) continue;
                if (langSb.length() > 0) langSb.append(" \u00b7 ");
                langSb.append(Translator.getLanguageDisplayName(code));
            }
        }
        if (!TextUtils.isEmpty(baseRole) && langSb.length() > 0) {
            return baseRole + " \u00b7 " + langSb;
        }
        return !TextUtils.isEmpty(baseRole) ? baseRole : langSb.toString();
    }

    static int resolveAutoAvatarColor(String name, int fallback) {
        if (!TextUtils.isEmpty(name)) {
            return AUTO_AVATAR_COLORS[(name.hashCode() & 0x7FFFFFFF) % AUTO_AVATAR_COLORS.length];
        }
        return fallback;
    }

    private static int resolveAvatarColor(JSONObject item, String name, int fallback) {
        String hex = item != null ? item.optString("avatarBg", "") : "";
        if (!TextUtils.isEmpty(hex)) {
            return parseColorSafe(hex, fallback);
        }
        return resolveAutoAvatarColor(name, fallback);
    }

    static String resolveLocalized(JSONObject obj, String keyField, String literalField, String fallback) {
        String key = obj.optString(keyField, "");
        if (!key.isEmpty()) {
            String translated = Translator.get(key);
            if (!TextUtils.isEmpty(translated) && !translated.equals(key)) {
                return translated;
            }
        }
        String lit = obj.optString(literalField, "");
        return !lit.isEmpty() ? lit : fallback;
    }

    static String resolveClientVersion(Activity activity) {
        String pkg = !TextUtils.isEmpty(Utils.pkgName) ? Utils.pkgName : activity.getPackageName();
        if (TextUtils.isEmpty(pkg)) return "";
        try {
            PackageInfo pi = activity.getPackageManager().getPackageInfo(pkg, 0);
            if (pi == null || pi.versionName == null) return "";
            String vn = ClientManager.normalizeVersion(pi.versionName);
            if (vn.isEmpty()) return "";
            long code = pi.getLongVersionCode();
            return code > 0 ? ("v" + vn + " (" + code + ")") : ("v" + vn);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static int resolveIconType(String iconName) {
        if ("telegram".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_TELEGRAM;
        if ("messages".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_MESSAGES;
        if ("vault".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_VAULT;
        if ("update".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_UPDATE;
        if ("backup".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_BACKUP;
        if ("bug".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_BUG;
        if ("code".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_CODE;
        if ("ghost".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_GHOST;
        if ("language".equalsIgnoreCase(iconName)) return UiVectorIcons.ICON_LANGUAGE;
        return UiVectorIcons.ICON_SPARKLES;
    }

    static int parseColorSafe(String hex, int fallback) {
        try {
            if (!TextUtils.isEmpty(hex)) return Color.parseColor(hex);
        } catch (Throwable ignored) {}
        return fallback;
    }

    static int monogramTextColor(UiDesign.Palette p, int avatarColor) {
        if (p != null && p.usesSolidBadges) {
            return ContrastGuard.bestOnColor(avatarColor);
        }
        int baseSurface = p != null
                ? ContrastGuard.compositeOver(p.cardFillTop, p.baseBg)
                : 0xFFFFFFFF;
        int orbFill = ContrastGuard.compositeOver(
                ContrastGuard.withAlpha(avatarColor, 30), baseSurface);
        return ContrastGuard.ensureContrast(avatarColor, orbFill, ContrastGuard.MIN_TEXT_CONTRAST);
    }

    static GradientDrawable createMonogramOrbDrawable(UiDesign.Palette p, int avatarColor) {
        final GradientDrawable orbBg;
        if (p != null && p.usesSolidBadges) {
            orbBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{avatarColor, darken(avatarColor, 0.80f)});
        } else {
            orbBg = new GradientDrawable();
            orbBg.setColor(Color.argb(30, Color.red(avatarColor), Color.green(avatarColor), Color.blue(avatarColor)));
        }
        orbBg.setShape(GradientDrawable.OVAL);
        return orbBg;
    }

    static int darken(int color, float factor) {
        return Color.rgb(
                Math.max(0, Math.round(Color.red(color) * factor)),
                Math.max(0, Math.round(Color.green(color) * factor)),
                Math.max(0, Math.round(Color.blue(color) * factor)));
    }

    static String extractInitial(String name, String handle) {
        String src = !TextUtils.isEmpty(name) ? name : handle;
        if (!TextUtils.isEmpty(src)) {
            for (int i = 0; i < src.length(); i++) {
                char ch = src.charAt(i);
                if (Character.isLetterOrDigit(ch)) {
                    return String.valueOf(ch).toUpperCase(Locale.ROOT);
                }
            }
        }
        return "T";
    }
}
