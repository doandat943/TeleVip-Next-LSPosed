package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.chats.ForumTopicsHelper;
import com.magiii.televipnext.features.chats.automation.AutoForwardConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
 * Bottom sheet for managing Auto-Forwarding Rules (source chat -> target chat, media-only,
 * keywords, without sender name, without caption).
 */
public final class AutoForwardSheet {

    private static final UiOptionSpec OPT_ADD_RULE =
            UiOptionSpec.of("AddRule", Keys.AutoForwardAddRule);
    private static final UiOptionSpec OPT_RULES =
            UiOptionSpec.of("Rules", Keys.AutoForwardRulesSection);

    public static final UiSheetSpec SPEC = UiSheetSpec
            .row(Keys.AutoForward, UiSheetSpec.TAB_CHATS, Keys.FiltersAutomationSettings)
            .keywords("auto forward redirect channel group mirror rule keyword media caption sender")
            .options(OPT_ADD_RULE, OPT_RULES)
            .build();

    private AutoForwardSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.AutoForward), 0.88f, 660).setFixedHeight(true);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            final AutoForwardConfig.State state = AutoForwardConfig.loadCopy();

            LinearLayout masterCard = ui.card();
            LinearLayout rulesCard = ui.card();
            LinearLayout rulesList = new LinearLayout(activity);
            rulesList.setOrientation(LinearLayout.VERTICAL);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable[] rebuildRef = new Runnable[1];
            Runnable persist = () -> {
                AutoForwardConfig.save(state);
                ui.applyEnabledAlpha(state.enabled, rulesCard);
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.masterInline(masterCard, Keys.AutoForward, null,
                    () -> state.enabled, v -> state.enabled = v, persist);
            ui.hint(masterCard, Keys.AutoForwardHint);
            content.addView(masterCard, UiSheetComponents.matchWrap());

            ui.sectionHeader(rulesCard, OPT_RULES.titleKey,
                    Color.rgb(14, 165, 233), UiVectorIcons.ICON_TELEGRAM);

            int pad = UiSheetComponents.dp(activity, 14);
            TextView addBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf, Translator.get(OPT_ADD_RULE.titleKey), UiSheetComponents.BUTTON_PRIMARY);
            addBtn.setOnClickListener(v -> showRuleEditor(activity, sheet, p, mediumTf, rtl, state, null, () -> {
                ensureMasterEnabled.run();
                persist.run();
                if (rebuildRef[0] != null) rebuildRef[0].run();
            }));
            LinearLayout.LayoutParams addLp = UiSheetComponents.matchWrap();
            addLp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, UiSheetComponents.dp(activity, 8));
            rulesCard.addView(addBtn, addLp);
            rulesCard.addView(rulesList, UiSheetComponents.matchWrap());
            ui.bind(addBtn, OPT_ADD_RULE);
            ui.bind(rulesCard, OPT_RULES);

            rebuildRef[0] = () -> {
                rulesList.removeAllViews();
                Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(UserConfig.getSelectedAccount());
                List<AutoForwardConfig.Rule> visibleRules = new ArrayList<>();
                for (AutoForwardConfig.Rule r : state.rules) {
                    if (r == null) continue;
                    if (!concealed.isEmpty()
                            && (concealed.contains(r.sourceDialogId) || concealed.contains(r.targetDialogId))) {
                        continue;
                    }
                    visibleRules.add(r);
                }
                if (visibleRules.isEmpty()) {
                    TextView empty = new TextView(activity);
                    empty.setText(Translator.get(Keys.AutoForwardEmpty));
                    empty.setTextColor(p.textSecondary);
                    empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding(pad, UiSheetComponents.dp(activity, 14), pad, UiSheetComponents.dp(activity, 18));
                    rulesList.addView(empty, UiSheetComponents.matchWrap());
                    return;
                }
                for (int i = 0; i < visibleRules.size(); i++) {
                    final AutoForwardConfig.Rule rule = visibleRules.get(i);
                    rulesList.addView(UiSheetComponents.createDivider(activity, p));

                    LinearLayout row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(pad, UiSheetComponents.dp(activity, 10), pad, UiSheetComponents.dp(activity, 10));

                    LinearLayout headerRow = new LinearLayout(activity);
                    headerRow.setOrientation(LinearLayout.HORIZONTAL);
                    headerRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    headerRow.setGravity(Gravity.CENTER_VERTICAL);

                    LinearLayout textCol = new LinearLayout(activity);
                    textCol.setOrientation(LinearLayout.VERTICAL);
                    textCol.setAlpha(rule.enabled ? 1.0f : 0.55f);

                    String src = !rule.sourceTitle.isEmpty() ? rule.sourceTitle : String.valueOf(rule.sourceDialogId);
                    String dst = !rule.targetTitle.isEmpty() ? rule.targetTitle : String.valueOf(rule.targetDialogId);
                    if (rule.targetTopicId > 0L) {
                        dst = ForumTopicsHelper.formatChatTopicLabel(dst, rule.targetTopicTitle, rule.targetTopicId);
                    }
                    String ruleArrow = rtl ? "  \u2190  " : "  \u2192  ";
                    String rulePairLabel = src + ruleArrow + dst;
                    TextView title = new TextView(activity);
                    title.setText(rulePairLabel);
                    title.setTextColor(p.textPrimary);
                    title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                    title.setTypeface(mediumTf);
                    title.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    title.setTextAlignment(android.view.View.TEXT_ALIGNMENT_GRAVITY);
                    textCol.addView(title, UiSheetComponents.matchWrap());

                    StringBuilder meta = new StringBuilder();
                    meta.append(rule.mediaOnly
                            ? Translator.get(Keys.AutoForwardMediaOnly)
                            : Translator.get(Keys.AutoForwardAllMessages));
                    if (rule.hideSenderName) meta.append(" · ").append(Translator.get(Keys.AutoForwardHideSender));
                    if (rule.hideCaption) meta.append(" · ").append(Translator.get(Keys.AutoForwardHideCaption));
                    if (rule.keywordFilter != null && !rule.keywordFilter.trim().isEmpty()) {
                        meta.append(" · ").append(rule.keywordFilter.trim());
                    }
                    TextView sub = new TextView(activity);
                    sub.setText(meta.toString());
                    sub.setTextColor(p.textSecondary);
                    sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
                    sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    sub.setTextAlignment(android.view.View.TEXT_ALIGNMENT_GRAVITY);
                    textCol.addView(sub, UiSheetComponents.matchWrap());

                    UiDesign.PillSwitchView ruleSw = new UiDesign.PillSwitchView(activity, rule.enabled, p);
                    LinearLayout.LayoutParams tcLp = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                            UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
                    if (rtl) {
                        swLp.rightMargin = UiSheetComponents.dp(activity, 12);
                        headerRow.addView(ruleSw, swLp);
                        headerRow.addView(textCol, tcLp);
                    } else {
                        tcLp.rightMargin = UiSheetComponents.dp(activity, 12);
                        headerRow.addView(textCol, tcLp);
                        headerRow.addView(ruleSw, swLp);
                    }
                    View.OnClickListener toggleRule = v -> {
                        rule.enabled = !rule.enabled;
                        ruleSw.setChecked(rule.enabled, true);
                        ruleSw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        textCol.setAlpha(rule.enabled ? 1.0f : 0.55f);
                        if (rule.enabled) {
                            ensureMasterEnabled.run();
                        }
                        persist.run();
                    };
                    ruleSw.setOnClickListener(toggleRule);
                    row.addView(headerRow, UiSheetComponents.matchWrap());

                    LinearLayout actions = new LinearLayout(activity);
                    actions.setOrientation(LinearLayout.HORIZONTAL);
                    actions.setPadding(0, UiSheetComponents.dp(activity, 6), 0, 0);

                    TextView editBtn = UiSheetComponents.createActionButton(
                            activity, p, mediumTf, Translator.get(Keys.AutoForwardEditRule), UiSheetComponents.BUTTON_SECONDARY);
                    editBtn.setOnClickListener(v -> showRuleEditor(activity, sheet, p, mediumTf, rtl, state, rule, () -> {
                        ensureMasterEnabled.run();
                        persist.run();
                        rebuildRef[0].run();
                    }));

                    TextView delBtn = UiSheetComponents.createActionButton(
                            activity, p, mediumTf, Translator.get(Keys.AutoForwardDeleteRule), UiSheetComponents.BUTTON_DANGER);
                    delBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.AutoForwardDeleteRule))
                            .setMessage(rulePairLabel)
                            .setPositiveButton(Translator.get(Keys.AutoForwardDeleteRule), () -> {
                                if (state.rules.remove(rule)) {
                                    persist.run();
                                    rebuildRef[0].run();
                                }
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show());

                    LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp1.setMarginEnd(UiSheetComponents.dp(activity, 8));
                    actions.addView(editBtn, lp1);
                    actions.addView(delBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(actions, UiSheetComponents.matchWrap());

                    rulesList.addView(row, UiSheetComponents.matchWrap());
                }
            };
            rebuildRef[0].run();

            content.addView(rulesCard, UiSheetComponents.topMarginLp(activity, 12));
            ui.applyEnabledAlpha(state.enabled, rulesCard);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void showRuleEditor(
            Activity activity,
            UiBottomSheet parentSheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            AutoForwardConfig.State state,
            AutoForwardConfig.Rule existing,
            Runnable onSaved) {
        final AutoForwardConfig.Rule draft = existing != null ? existing.copy() : new AutoForwardConfig.Rule();

        // Push rule editor as a sub-page on parentSheet so UiChatPickerPage stacks cleanly above it
        LinearLayout page = parentSheet.pushPage(
                Translator.get(existing != null ? Keys.AutoForwardEditRule : Keys.AutoForwardAddRule), null);
        if (page == null) return;

        int pad = UiSheetComponents.dp(activity, 14);
        LinearLayout chatsCard = UiSheetComponents.createCard(activity, p);
        chatsCard.setPadding(pad, pad, pad, pad);

        TextView srcBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf,
                draft.sourceDialogId != 0L
                        ? (Translator.get(Keys.AutoForwardSourceChat) + ": " + draft.sourceTitle)
                        : Translator.get(Keys.AutoForwardPickSource),
                UiSheetComponents.BUTTON_SECONDARY);
        srcBtn.setOnClickListener(v -> pickSingleChat(activity, parentSheet, p, mediumTf, rtl,
                Translator.get(Keys.AutoForwardPickSource), (did, title) -> {
                    draft.sourceDialogId = did;
                    draft.sourceTitle = title;
                    srcBtn.setText(Translator.get(Keys.AutoForwardSourceChat) + ": " + title);
                }));
        chatsCard.addView(srcBtn, UiSheetComponents.matchWrap());

        final TextView topicBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, "", UiSheetComponents.BUTTON_SECONDARY);
        final Runnable syncTopicBtn = () -> {
            int acc = UserConfig.getSelectedAccount();
            boolean show = draft.targetDialogId < 0L
                    && (draft.targetTopicId > 0L || ForumTopicsHelper.isForumDialog(acc, draft.targetDialogId));
            topicBtn.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show) return;
            String value = draft.targetTopicId > 0L
                    ? ForumTopicsHelper.formatChatTopicLabel("", draft.targetTopicTitle, draft.targetTopicId)
                    : Translator.get(Keys.AutoForwardTopicDefault);
            topicBtn.setText(Translator.get(Keys.AutoForwardTargetTopic) + ": " + value);
        };

        TextView dstBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf,
                draft.targetDialogId != 0L
                        ? (Translator.get(Keys.AutoForwardTargetChat) + ": " + draft.targetTitle)
                        : Translator.get(Keys.AutoForwardPickTarget),
                UiSheetComponents.BUTTON_SECONDARY);
        dstBtn.setOnClickListener(v -> pickSingleChat(activity, parentSheet, p, mediumTf, rtl,
                Translator.get(Keys.AutoForwardPickTarget), (did, title) -> {
                    if (did != draft.targetDialogId) {
                        draft.targetTopicId = 0L;
                        draft.targetTopicTitle = "";
                    }
                    draft.targetDialogId = did;
                    draft.targetTitle = title;
                    dstBtn.setText(Translator.get(Keys.AutoForwardTargetChat) + ": " + title);
                    syncTopicBtn.run();
                }));
        chatsCard.addView(dstBtn, UiSheetComponents.topMarginLp(activity, 8));

        topicBtn.setOnClickListener(v -> ForumTopicPickerPage.openSingleSelect(
                activity,
                parentSheet,
                p,
                mediumTf,
                rtl,
                UserConfig.getSelectedAccount(),
                draft.targetDialogId,
                draft.targetTitle,
                draft.targetTopicId,
                (topicId, topicTitle) -> {
                    draft.targetTopicId = Math.max(0L, topicId);
                    draft.targetTopicTitle = topicTitle != null ? topicTitle : "";
                    syncTopicBtn.run();
                }));
        chatsCard.addView(topicBtn, UiSheetComponents.topMarginLp(activity, 8));
        syncTopicBtn.run();

        EditText kwEdit = UiSheetComponents.createInput(activity, p, rtl, Translator.get(Keys.AutoForwardKeywordHint));
        kwEdit.setInputType(InputType.TYPE_CLASS_TEXT);
        kwEdit.setText(draft.keywordFilter);
        chatsCard.addView(kwEdit, UiSheetComponents.topMarginLp(activity, 10));
        page.addView(chatsCard, UiSheetComponents.matchWrap());

        LinearLayout optsCard = UiSheetComponents.createCard(activity, p);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optsCard,
                Translator.get(Keys.AutoForwardMediaOnly), null,
                () -> draft.mediaOnly, v -> draft.mediaOnly = v, null, false);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optsCard,
                Translator.get(Keys.AutoForwardHideSender), null,
                () -> draft.hideSenderName, v -> draft.hideSenderName = v, null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optsCard,
                Translator.get(Keys.AutoForwardHideCaption), null,
                () -> draft.hideCaption, v -> draft.hideCaption = v, null, true);
        page.addView(optsCard, UiSheetComponents.topMarginLp(activity, 12));

        TextView saveBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf, Translator.get(Keys.Done), UiSheetComponents.BUTTON_PRIMARY);
        saveBtn.setOnClickListener(v -> {
            if (draft.sourceDialogId == 0L || draft.targetDialogId == 0L
                    || draft.sourceDialogId == draft.targetDialogId) {
                parentSheet.showToast(Translator.get(Keys.AutoForwardInvalidChats));
                return;
            }
            if (AutoForwardConfig.wouldCreateCycle(state.rules, draft, existing)) {
                parentSheet.showToast(Translator.get(Keys.AutoForwardCycleError));
                return;
            }
            draft.keywordFilter = kwEdit.getText() != null ? kwEdit.getText().toString().trim() : "";
            if (existing != null) {
                int idx = state.rules.indexOf(existing);
                if (idx >= 0) state.rules.set(idx, draft);
            } else if (state.rules.size() < AutoForwardConfig.MAX_RULES) {
                state.rules.add(draft);
            } else {
                parentSheet.showToast(Translator.get(Keys.CommonLabelParen,
                        Translator.get(Keys.AutoForwardRulesSection),
                        state.rules.size() + "/" + AutoForwardConfig.MAX_RULES));
                return;
            }
            if (onSaved != null) onSaved.run();
            parentSheet.popPage();
        });
        page.addView(saveBtn, UiSheetComponents.topMarginLp(activity, 12));
    }

    private interface SingleChatCallback {
        void onPicked(long dialogId, String title);
    }

    private static void pickSingleChat(
            Activity activity,
            UiBottomSheet parentSheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String title,
            SingleChatCallback cb) {
        final Map<Long, String> chosen = new LinkedHashMap<>();
        final long[] tappedId = {0L};
        final String[] tappedTitle = {""};
        final boolean[] handled = {false};
        UiChatPickerPage.SelectionAdapter adapter = new UiChatPickerPage.SelectionAdapter() {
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
        };
        UiChatPickerPage.open(activity, parentSheet, p, mediumTf, rtl, title, adapter, () -> {
            if (handled[0] || tappedId[0] == 0L) return;
            handled[0] = true;
            final long did = tappedId[0];
            final String chatTitle = tappedTitle[0];
            Runnable deliver = () -> {
                if (cb != null) cb.onPicked(did, chatTitle);
            };
            if (!parentSheet.popPageThen(deliver)) {
                parentSheet.content.postDelayed(() -> {
                    if (!activity.isFinishing() && parentSheet.dialog.isShowing()) {
                        parentSheet.popPageThen(deliver);
                    }
                }, 280L);
            }
        });
    }
}
