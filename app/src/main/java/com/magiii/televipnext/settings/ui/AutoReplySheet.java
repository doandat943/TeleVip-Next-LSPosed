package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.chats.AutoReplyConfig;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;

/**
 * Settings sheet for Auto-Reply / Out of Office with customizable message, per-user cooldown,
 * bot guard, and excluded chat picker.
 */
public final class AutoReplySheet {

    private static final int[] COOLDOWN_OPTIONS = {5, 15, 60, 240, 1440};

    private AutoReplySheet() {}

    public static void show(Context context, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = context instanceof Activity ? (Activity) context : null;
        if (activity == null || activity.isFinishing()) return;

        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        boolean rtl = Translator.isRtl();
        AutoReplyConfig.State state = AutoReplyConfig.load();

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.AutoReply),
                null, 0.86f, 680).setFixedHeight(true);
        sheet.enableKeyboardInsets();

        Runnable persist = () -> {
            AutoReplyConfig.save(state);
            if (onChanged != null) onChanged.run();
        };

        LinearLayout optCard = UiSheetComponents.createCard(activity, p);
        UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, optCard,
                Translator.get(Keys.AutoReply),
                Translator.get(Keys.AutoReplyDesc),
                () -> state.enabled,
                v -> { state.enabled = v; persist.run(); },
                null, false);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optCard,
                Translator.get(Keys.AutoReplyPrivateOnly),
                null,
                () -> state.privateChatsOnly,
                v -> { state.privateChatsOnly = v; persist.run(); },
                null, true);
        UiSheetComponents.addToggleRow(activity, p, null, rtl, optCard,
                Translator.get(Keys.AutoReplyIgnoreBots),
                null,
                () -> state.ignoreBots,
                v -> { state.ignoreBots = v; persist.run(); },
                null, true);
        LinearLayout.LayoutParams olp = UiSheetComponents.matchWrap();
        olp.bottomMargin = UiSheetComponents.dp(activity, 10);
        sheet.content.addView(optCard, olp);

        // Reply message editor card
        LinearLayout msgCard = UiSheetComponents.createCard(activity, p);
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
        rlp.setMargins(pad, 0, pad, UiSheetComponents.dp(activity, 10));
        msgCard.addView(replyEt, rlp);

        TextView saveMsgBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                Translator.get(Keys.Done), UiSheetComponents.BUTTON_PRIMARY);
        saveMsgBtn.setOnClickListener(v -> {
            state.replyText = replyEt.getText().toString().trim();
            persist.run();
        });
        LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiSheetComponents.dp(activity, 42));
        sblp.setMargins(pad, 0, pad, pad);
        msgCard.addView(saveMsgBtn, sblp);

        LinearLayout.LayoutParams mlp = UiSheetComponents.matchWrap();
        mlp.bottomMargin = UiSheetComponents.dp(activity, 10);
        sheet.content.addView(msgCard, mlp);

        // Cooldown chips card
        LinearLayout cdCard = UiSheetComponents.createCard(activity, p);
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
                    persist.run();
                },
                false);
        LinearLayout.LayoutParams clp = UiSheetComponents.matchWrap();
        clp.bottomMargin = UiSheetComponents.dp(activity, 10);
        sheet.content.addView(cdCard, clp);

        // Excluded chats card
        LinearLayout exCard = UiSheetComponents.createCard(activity, p);
        final TextView[] exRowRef = new TextView[1];
        exRowRef[0] = UiSheetComponents.addActionRow(activity, p, mediumTf, rtl, exCard,
                Translator.get(Keys.AutoReplyExcludedChats) + " (" + state.excludedChats.size() + ")",
                p.accentBlue,
                false,
                () -> UiChatPickerPage.open(
                        activity, sheet, p, mediumTf, rtl,
                        Translator.get(Keys.AutoReplyExcludedChats),
                        UiChatPickerPage.forMap(state.excludedChats),
                        () -> {
                            persist.run();
                            if (exRowRef[0] != null) {
                                exRowRef[0].setText(Translator.get(Keys.AutoReplyExcludedChats)
                                        + " (" + state.excludedChats.size() + ")");
                            }
                        }));
        UiSheetComponents.addCardHint(activity, p, rtl, exCard, Translator.get(Keys.AutoReplyExcludedChatsDesc));
        sheet.content.addView(exCard, UiSheetComponents.matchWrap());

        sheet.present(p.light);
    }
}
