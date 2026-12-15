package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.chats.automation.AutoReplyConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.Map;
import java.util.Set;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
/**
 * Settings sheet for Auto-Reply / Out of Office with customizable message, per-user cooldown,
 * bot guard, and excluded chat picker.
 */
public final class AutoReplySheet {

    private static final int[] COOLDOWN_OPTIONS = {5, 15, 60, 240, 1440};

    private AutoReplySheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            AutoReplyConfig.State state = AutoReplyConfig.load();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.AutoReply),
                    null, 0.86f, 680).setFixedHeight(true);
            sheet.enableKeyboardInsets();

            LinearLayout masterCard = UiSheetComponents.createCard(activity, p);
            LinearLayout subOptCard = UiSheetComponents.createCard(activity, p);
            LinearLayout msgCard = UiSheetComponents.createCard(activity, p);
            LinearLayout cdCard = UiSheetComponents.createCard(activity, p);
            LinearLayout exCard = UiSheetComponents.createCard(activity, p);

            Runnable syncDimming = () -> {
                float alpha = state.enabled ? 1.0f : 0.55f;
                subOptCard.setAlpha(alpha);
                msgCard.setAlpha(alpha);
                cdCard.setAlpha(alpha);
                exCard.setAlpha(alpha);
            };

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            Runnable persist = () -> {
                AutoReplyConfig.save(state);
                syncDimming.run();
                if (onChanged != null) onChanged.run();
            };
            Runnable ensureMasterEnabled = () -> {
                if (!state.enabled) {
                    state.enabled = true;
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, masterCard,
                    Translator.get(Keys.AutoReply),
                    Translator.get(Keys.AutoReplyDesc),
                    () -> state.enabled,
                    v -> { state.enabled = v; persist.run(); },
                    null, false);
            LinearLayout.LayoutParams mcLp = UiSheetComponents.matchWrap();
            mcLp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(masterCard, mcLp);

            UiSheetComponents.addToggleRow(activity, p, null, rtl, subOptCard,
                    Translator.get(Keys.AutoReplyPrivateOnly),
                    null,
                    () -> state.privateChatsOnly,
                    v -> { if (v) ensureMasterEnabled.run(); state.privateChatsOnly = v; persist.run(); },
                    null, false);
            UiSheetComponents.addToggleRow(activity, p, null, rtl, subOptCard,
                    Translator.get(Keys.AutoReplyIgnoreBots),
                    null,
                    () -> state.ignoreBots,
                    v -> { if (v) ensureMasterEnabled.run(); state.ignoreBots = v; persist.run(); },
                    null, true);
            LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
            olp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(subOptCard, olp);

            // Reply message editor card
            int pad = UiSheetComponents.dp(activity, 14);
            TextView msgLabel = UiSheetComponents.addCardHint(activity, p, rtl, msgCard, Translator.get(Keys.AutoReplyMessageLabel));
            if (msgLabel.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams lblLp = (LinearLayout.LayoutParams) msgLabel.getLayoutParams();
                lblLp.setMargins(pad, pad, pad, UiSheetComponents.dp(activity, 6));
                msgLabel.setLayoutParams(lblLp);
            }

            EditText replyEt = UiSheetComponents.createInput(activity, p, rtl, AutoReplyConfig.DEFAULT_REPLY_TEXT);
            replyEt.setSingleLine(false);
            replyEt.setMaxLines(4);
            replyEt.setText(state.replyText);
            LinearLayout.LayoutParams rlp = UiSheetComponents.matchWrap();
            rlp.setMargins(pad, 0, pad, UiSheetComponents.dp(activity, 8));
            msgCard.addView(replyEt, rlp);

            EditText kwEt = UiSheetComponents.createInput(
                    activity, p, rtl, Translator.get(Keys.AutoReplyKeywordHint));
            kwEt.setInputType(InputType.TYPE_CLASS_TEXT);
            kwEt.setSingleLine(true);
            kwEt.setText(state.keywordFilter);
            LinearLayout.LayoutParams kwLp = UiSheetComponents.matchWrap();
            kwLp.setMargins(pad, 0, pad, UiSheetComponents.dp(activity, 10));
            msgCard.addView(kwEt, kwLp);

            TextView saveMsgBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.Done), UiSheetComponents.BUTTON_PRIMARY);
            saveMsgBtn.setOnClickListener(v -> {
                state.replyText = replyEt.getText() != null ? replyEt.getText().toString().trim() : "";
                state.keywordFilter = kwEt.getText() != null ? kwEt.getText().toString().trim() : "";
                if (!state.replyText.isEmpty() || !state.keywordFilter.isEmpty()) {
                    ensureMasterEnabled.run();
                }
                persist.run();
                replyEt.clearFocus();
                kwEt.clearFocus();
                try {
                    InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null && replyEt.getWindowToken() != null) {
                        imm.hideSoftInputFromWindow(replyEt.getWindowToken(), 0);
                    }
                } catch (Throwable ignored) {}
                sheet.showToast(Translator.get(Keys.Done));
            });
            LinearLayout.LayoutParams sblp = UiSheetComponents.matchWrap();
            sblp.setMargins(pad, 0, pad, pad);
            msgCard.addView(saveMsgBtn, sblp);

            LinearLayout.LayoutParams mlp = UiSheetComponents.matchWrap();
            mlp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(msgCard, mlp);

            // Cooldown chips card
            String[] cdLabels = {"5m", "15m", "1h", "4h", "24h"};
            int curIdx = 2;
            for (int i = 0; i < COOLDOWN_OPTIONS.length; i++) {
                if (COOLDOWN_OPTIONS[i] == state.cooldownMinutes) { curIdx = i; break; }
            }
            final int[] sel = {curIdx};
            UiSheetComponents.addChipSelectorRow(activity, p, mediumTf, rtl, cdCard,
                    Translator.get(Keys.AutoReplyCooldownLabel), cdLabels,
                    () -> sel[0],
                    idx -> {
                        sel[0] = idx;
                        state.cooldownMinutes = COOLDOWN_OPTIONS[idx];
                        ensureMasterEnabled.run();
                        persist.run();
                    },
                    false);
            LinearLayout.LayoutParams clp = UiSheetComponents.matchWrap();
            clp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(cdCard, clp);

            // Excluded chats card
            final TextView[] exRowRef = new TextView[1];
            exRowRef[0] = UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, exCard,
                    Translator.get(Keys.CommonCountBadge,
                            Translator.get(Keys.AutoReplyExcludedChats), countVisibleExcluded(state.excludedChats)),
                    p.tokens.accentText,
                    false,
                    () -> UiChatPickerPage.open(
                            activity, sheet, p, mediumTf, rtl,
                            Translator.get(Keys.AutoReplyExcludedChats),
                            UiChatPickerPage.forMap(state.excludedChats),
                            () -> {
                                if (!state.excludedChats.isEmpty()) {
                                    ensureMasterEnabled.run();
                                }
                                persist.run();
                                if (exRowRef[0] != null) {
                                    exRowRef[0].setText(Translator.get(Keys.CommonCountBadge,
                                            Translator.get(Keys.AutoReplyExcludedChats), countVisibleExcluded(state.excludedChats)));
                                }
                            }));
            UiSheetComponents.addCardHint(activity, p, rtl, exCard, Translator.get(Keys.AutoReplyExcludedChatsDesc));
            sheet.content.addView(exCard, UiSheetComponents.matchWrap());

            sheet.dialog.setOnDismissListener(d -> {
                String latestReply = replyEt.getText() != null ? replyEt.getText().toString().trim() : "";
                String prevReply = state.replyText != null ? state.replyText : "";
                String latestKw = kwEt.getText() != null ? kwEt.getText().toString().trim() : "";
                String prevKw = state.keywordFilter != null ? state.keywordFilter : "";
                if (!latestReply.equals(prevReply) || !latestKw.equals(prevKw)) {
                    state.replyText = latestReply;
                    state.keywordFilter = latestKw;
                    if (!latestReply.isEmpty() || !latestKw.isEmpty()) {
                        ensureMasterEnabled.run();
                    }
                    persist.run();
                }
            });

            syncDimming.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static int countVisibleExcluded(Map<Long, String> excludedChats) {
        if (excludedChats == null || excludedChats.isEmpty()) return 0;
        Set<Long> concealed = HiddenChatsSession.getConcealedDialogs(UserConfig.getSelectedAccount());
        if (concealed.isEmpty()) return excludedChats.size();
        int visible = 0;
        for (Long did : excludedChats.keySet()) {
            if (did != null && !concealed.contains(did)) {
                visible++;
            }
        }
        return visible;
    }
}
