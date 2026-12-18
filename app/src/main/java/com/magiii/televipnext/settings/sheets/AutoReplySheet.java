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
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.uikit.UiValuePickerRow;
/**
 * Settings sheet for Auto-Reply / Out of Office with customizable message, per-user cooldown,
 * bot guard, and excluded chat picker.
 */
public final class AutoReplySheet {

    private static final UiOptionSpec OPT_PRIVATE_ONLY = UiOptionSpec.of("PrivateOnly", Keys.AutoReplyPrivateOnly);
    private static final UiOptionSpec OPT_IGNORE_BOTS = UiOptionSpec.of("IgnoreBots", Keys.AutoReplyIgnoreBots);
    private static final UiOptionSpec OPT_MESSAGE = UiOptionSpec.of("Message", Keys.AutoReplyMessageLabel);
    private static final UiOptionSpec OPT_COOLDOWN = UiOptionSpec.of("Cooldown", Keys.AutoReplyCooldownLabel);
    private static final UiOptionSpec OPT_EXCLUDED_CHATS = UiOptionSpec.of(
            "ExcludedChats", Keys.AutoReplyExcludedChats, Keys.AutoReplyExcludedChatsDesc);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.AutoReply, UiSheetSpec.TAB_CHATS, Keys.FiltersAutomationSettings)
            .keywords("auto reply away afk automatic respond message cooldown")
            .options(
                    OPT_PRIVATE_ONLY,
                    OPT_IGNORE_BOTS,
                    OPT_MESSAGE,
                    OPT_COOLDOWN,
                    OPT_EXCLUDED_CHATS)
            .build();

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
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            sheet.enableKeyboardInsets();

            LinearLayout masterCard = ui.card();
            LinearLayout subOptCard = ui.card();
            LinearLayout msgCard = ui.card();
            LinearLayout cdCard = ui.card();
            LinearLayout exCard = ui.card();

            Runnable syncDimming = () ->
                    ui.applyEnabledAlpha(state.enabled, subOptCard, msgCard, cdCard, exCard);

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

            masterSwRef[0] = ui.masterInline(masterCard, Keys.AutoReply, Keys.AutoReplyDesc,
                    () -> state.enabled,
                    v -> { state.enabled = v; persist.run(); },
                    null);
            LinearLayout.LayoutParams mcLp = UiSheetComponents.matchWrap();
            mcLp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(masterCard, mcLp);

            ui.toggle(subOptCard, OPT_PRIVATE_ONLY,
                    () -> state.privateChatsOnly,
                    v -> { if (v) ensureMasterEnabled.run(); state.privateChatsOnly = v; persist.run(); },
                    null, false);
            ui.toggle(subOptCard, OPT_IGNORE_BOTS,
                    () -> state.ignoreBots,
                    v -> { if (v) ensureMasterEnabled.run(); state.ignoreBots = v; persist.run(); },
                    null, true);
            LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
            olp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(subOptCard, olp);

            int pad = UiSheetComponents.dp(activity, 14);
            TextView msgLabel = ui.hint(msgCard, Keys.AutoReplyMessageLabel);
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
            ui.bind(msgCard, OPT_MESSAGE);

            LinearLayout.LayoutParams mlp = UiSheetComponents.matchWrap();
            mlp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(msgCard, mlp);

            String[] cdLabels = {"5m", "15m", "1h", "4h", "24h"};
            UiValuePickerRow.Spec cdSpec = UiValuePickerRow.Spec
                    .builder(Translator.get(Keys.AutoReplyCooldownLabel), 1, 1440,
                            Math.max(1, Math.min(1440, state.cooldownMinutes)))
                    .step(5)
                    .presets(COOLDOWN_OPTIONS, cdLabels)
                    .equalWidthPresets(true)
                    .stepper(true)
                    .directEdit(true)
                    .slider(false)
                    .inputHint("1 \u2013 1440 min")
                    .formatter(AutoReplySheet::formatCooldownMinutes)
                    .onChanged((val, fromUser, finished) -> {
                        if (!fromUser) return;
                        state.cooldownMinutes = val;
                        if (finished) {
                            ensureMasterEnabled.run();
                            persist.run();
                        }
                    })
                    .build();
            ui.valuePicker(cdCard, OPT_COOLDOWN, cdSpec, false);
            LinearLayout.LayoutParams clp = UiSheetComponents.matchWrap();
            clp.bottomMargin = UiSheetComponents.dp(activity, 10);
            sheet.content.addView(cdCard, clp);

            final TextView[] exRowRef = new TextView[1];
            exRowRef[0] = ui.actionText(exCard, null,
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
            ui.bind(exRowRef[0], OPT_EXCLUDED_CHATS);
            ui.hint(exCard, Keys.AutoReplyExcludedChatsDesc);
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

    private static String formatCooldownMinutes(int minutes) {
        if (minutes < 60) return minutes + "m";
        if (minutes % 60 == 0) return (minutes / 60) + "h";
        return (minutes / 60) + "h " + (minutes % 60) + "m";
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
