package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.chats.ForumTopicsHelper;
import com.magiii.televipnext.features.chats.ForumTopicsHelper.TopicInfo;

import java.util.List;

/**
 * Reusable forum topic picker sub-page pushed onto {@link UiBottomSheet}.
 * Supports both single-select (e.g. Auto-Forward target topic) and multi-select
 * (e.g. Anti-Delete per-topic filter), with SQLite cached topics and manual Topic ID entry.
 */
final class ForumTopicPickerPage {

    interface SingleSelectCallback {
        void onSelected(long topicId, String topicTitle);
    }

    interface MultiSelectAdapter {
        boolean isSelected(long topicId);

        void setSelected(long topicId, String topicTitle, boolean selected);
    }

    private ForumTopicPickerPage() {}

    static void openSingleSelect(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int account,
            long dialogId,
            String chatTitle,
            long currentTopicId,
            SingleSelectCallback onPicked) {
        if (activity == null || sheet == null || dialogId >= 0L) return;
        String pageTitle = Translator.get(Keys.AutoForwardPickTopic);
        LinearLayout page = sheet.pushPage(pageTitle, null);
        if (page == null) return;

        int pad = UiSheetComponents.dp(activity, 14);
        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        LinearLayout listBody = new LinearLayout(activity);
        listBody.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(listBody, UiSheetComponents.matchWrap());
        page.addView(listCard, UiSheetComponents.matchWrap());

        LinearLayout manualCard = buildManualTopicCard(activity, sheet, p, mediumTf, rtl,
                (topicId, label) -> {
                    if (onPicked != null) onPicked.onSelected(topicId, label);
                    sheet.popPage();
                });
        page.addView(manualCard, UiSheetComponents.topMarginLp(activity, 12));

        TextView loadingTv = makeCenteredNote(activity, p, Translator.get(Keys.AutoForwardLoadingTopics), pad);
        listBody.addView(loadingTv, UiSheetComponents.matchWrap());

        ForumTopicsHelper.loadTopicsAsync(account, dialogId, topics -> {
            if (activity.isFinishing() || !sheet.dialog.isShowing()) return;
            listBody.removeAllViews();

            addSingleRow(activity, p, mediumTf, rtl, listBody,
                    Translator.get(Keys.AutoForwardTopicDefault),
                    chatTitle,
                    currentTopicId == 0L,
                    false,
                    () -> {
                        if (onPicked != null) onPicked.onSelected(0L, "");
                        sheet.popPage();
                    });

            if (topics == null || topics.isEmpty()) {
                listBody.addView(UiSheetComponents.createDivider(activity, p));
                listBody.addView(makeCenteredNote(
                        activity, p, Translator.get(Keys.AutoForwardNoTopics), pad),
                        UiSheetComponents.matchWrap());
                return;
            }
            for (TopicInfo ti : topics) {
                if (ti == null || ti.topicId <= 0L) continue;
                final String cleanTitle = !ti.title.isEmpty()
                        ? ti.title
                        : (ti.topicId == ForumTopicsHelper.GENERAL_TOPIC_ID ? "General" : String.valueOf(ti.topicId));
                addSingleRow(activity, p, mediumTf, rtl, listBody,
                        ti.displayLabel(),
                        "ID " + ti.topicId,
                        currentTopicId == ti.topicId,
                        true,
                        () -> {
                            if (onPicked != null) onPicked.onSelected(ti.topicId, cleanTitle);
                            sheet.popPage();
                        });
            }
        });
    }

    static void openMultiSelect(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int account,
            long dialogId,
            String chatTitle,
            MultiSelectAdapter adapter,
            Runnable onChanged) {
        if (activity == null || sheet == null || adapter == null || dialogId >= 0L) return;
        String title = (chatTitle != null && !chatTitle.trim().isEmpty())
                ? (Translator.get(Keys.DeletedPickTopics) + " \u00B7 " + chatTitle.trim())
                : Translator.get(Keys.DeletedPickTopics);
        LinearLayout page = sheet.pushPage(title, null);
        if (page == null) return;

        int pad = UiSheetComponents.dp(activity, 14);
        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        LinearLayout listBody = new LinearLayout(activity);
        listBody.setOrientation(LinearLayout.VERTICAL);
        listCard.addView(listBody, UiSheetComponents.matchWrap());
        page.addView(listCard, UiSheetComponents.matchWrap());

        final Runnable[] rebuildRef = new Runnable[1];
        final List<TopicInfo>[] loadedTopics = new List[]{null};

        LinearLayout manualCard = buildManualTopicCard(activity, sheet, p, mediumTf, rtl,
                (topicId, label) -> {
                    adapter.setSelected(topicId, label, true);
                    if (onChanged != null) onChanged.run();
                    if (rebuildRef[0] != null) rebuildRef[0].run();
                    sheet.showToast("#" + topicId);
                });
        page.addView(manualCard, UiSheetComponents.topMarginLp(activity, 12));

        TextView doneBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.Done), UiSheetComponents.BUTTON_PRIMARY);
        doneBtn.setOnClickListener(v -> sheet.popPage());
        page.addView(doneBtn, UiSheetComponents.topMarginLp(activity, 12));

        rebuildRef[0] = () -> {
            listBody.removeAllViews();
            List<TopicInfo> topics = loadedTopics[0];
            if (topics == null) {
                listBody.addView(makeCenteredNote(
                        activity, p, Translator.get(Keys.AutoForwardLoadingTopics), pad),
                        UiSheetComponents.matchWrap());
                return;
            }
            if (topics.isEmpty()) {
                listBody.addView(makeCenteredNote(
                        activity, p, Translator.get(Keys.AutoForwardNoTopics), pad),
                        UiSheetComponents.matchWrap());
                return;
            }
            for (int i = 0; i < topics.size(); i++) {
                TopicInfo ti = topics.get(i);
                if (ti == null || ti.topicId <= 0L) continue;
                final String cleanTitle = !ti.title.isEmpty()
                        ? ti.title
                        : (ti.topicId == ForumTopicsHelper.GENERAL_TOPIC_ID ? "General" : String.valueOf(ti.topicId));
                addMultiRow(activity, p, mediumTf, rtl, listBody,
                        ti.displayLabel(),
                        "ID " + ti.topicId,
                        adapter.isSelected(ti.topicId),
                        i > 0,
                        next -> {
                            adapter.setSelected(ti.topicId, cleanTitle, next);
                            if (onChanged != null) onChanged.run();
                        });
            }
        };
        rebuildRef[0].run();

        ForumTopicsHelper.loadTopicsAsync(account, dialogId, topics -> {
            if (activity.isFinishing() || !sheet.dialog.isShowing()) return;
            loadedTopics[0] = topics;
            rebuildRef[0].run();
        });
    }

    private static LinearLayout buildManualTopicCard(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            SingleSelectCallback onApply) {
        int pad = UiSheetComponents.dp(activity, 14);
        LinearLayout card = UiSheetComponents.createCard(activity, p);
        card.setPadding(pad, UiSheetComponents.dp(activity, 12), pad, pad);

        TextView lbl = new TextView(activity);
        lbl.setText(Translator.get(Keys.DeletedTopicManualId));
        lbl.setTextColor(p.textSecondary);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        lbl.setTypeface(mediumTf);
        lbl.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        lbl.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        card.addView(lbl, UiSheetComponents.matchWrap());

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);

        EditText idEdit = UiSheetComponents.createInput(
                activity, p, rtl, Translator.get(Keys.DeletedTopicManualHint));
        idEdit.setInputType(InputType.TYPE_CLASS_NUMBER);

        TextView addBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.Done), UiSheetComponents.BUTTON_SECONDARY);
        addBtn.setOnClickListener(v -> {
            String raw = idEdit.getText() != null ? idEdit.getText().toString().trim() : "";
            long parsed = parsePositiveTopicId(raw);
            if (parsed <= 0L) {
                sheet.showToast(Translator.get(Keys.AutoForwardTopicIdInvalid), true);
                return;
            }
            sheet.hideKeyboard();
            idEdit.setText("");
            String label = parsed == ForumTopicsHelper.GENERAL_TOPIC_ID ? "General" : String.valueOf(parsed);
            if (onApply != null) onApply.onSelected(parsed, label);
        });

        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        editLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
        row.addView(idEdit, editLp);
        row.addView(addBtn, UiSheetComponents.wrapWrap());
        card.addView(row, UiSheetComponents.topMarginLp(activity, 8));
        return card;
    }

    static long parsePositiveTopicId(String raw) {
        if (raw == null) return 0L;
        String trimmed = raw.trim();
        if (trimmed.startsWith("#")) trimmed = trimmed.substring(1).trim();
        if (trimmed.isEmpty()) return 0L;
        try {
            long val = Long.parseLong(trimmed);
            return (val > 0L && val <= Integer.MAX_VALUE) ? val : 0L;
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static TextView makeCenteredNote(Activity activity, UiDesign.Palette p, String text, int pad) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(p.textSecondary);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(pad, UiSheetComponents.dp(activity, 16), pad, UiSheetComponents.dp(activity, 16));
        return tv;
    }

    private static void addSingleRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parent,
            String title,
            String subtitle,
            boolean selected,
            boolean withDivider,
            Runnable onClick) {
        if (withDivider) {
            parent.addView(UiSheetComponents.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 52));
        row.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(title);
        titleTv.setTextColor(selected
                ? ContrastGuard.ensureContrast(p.tokens.accentText, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST)
                : p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(titleTv, UiSheetComponents.matchWrap());

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView subTv = new TextView(activity);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            col.addView(subTv, UiSheetComponents.topMarginLp(activity, 2));
        }

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMarginEnd(UiSheetComponents.dp(activity, 10));
        row.addView(col, colLp);

        if (selected) {
            TextView check = new TextView(activity);
            check.setText("\u2713");
            check.setTextColor(ContrastGuard.ensureContrast(p.tokens.accentText, p.cardFillTop, ContrastGuard.MIN_TEXT_CONTRAST));
            check.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
            check.setTypeface(mediumTf);
            row.addView(check, UiSheetComponents.wrapWrap());
        }

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onClick != null) onClick.run();
        });
        parent.addView(row, UiSheetComponents.matchWrap());
    }

    private static void addMultiRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout parent,
            String title,
            String subtitle,
            boolean initialChecked,
            boolean withDivider,
            java.util.function.Consumer<Boolean> onToggle) {
        if (withDivider) {
            parent.addView(UiSheetComponents.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(UiSheetComponents.dp(activity, 52));
        row.setPadding(
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10),
                UiSheetComponents.dp(activity, 16),
                UiSheetComponents.dp(activity, 10));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText(title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        titleTv.setTypeface(mediumTf);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        col.addView(titleTv, UiSheetComponents.matchWrap());

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView subTv = new TextView(activity);
            subTv.setText(subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            col.addView(subTv, UiSheetComponents.topMarginLp(activity, 2));
        }

        final boolean[] checked = {initialChecked};
        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, initialChecked, p);

        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.setMarginEnd(UiSheetComponents.dp(activity, 12));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
        row.addView(col, colLp);
        row.addView(sw, swLp);

        View.OnClickListener toggle = v -> {
            checked[0] = !checked[0];
            sw.setChecked(checked[0], true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onToggle != null) onToggle.accept(checked[0]);
        };
        row.setOnClickListener(toggle);
        sw.setOnClickListener(toggle);
        parent.addView(row, UiSheetComponents.matchWrap());
    }
}
