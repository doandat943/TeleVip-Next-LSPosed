package com.magiii.televipnext.features.messages.menu;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.BookmarkEntry;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
/**
 * Bottom sheet displaying bookmarked messages (FR-125) for the active chat or across all chats,
 * with swipeable fixed-height tabs, 1-tap jump to message, and quick deletion.
 */
public final class MessageBookmarksSheet {

    public interface JumpCallback {
        void onJump(BookmarkEntry entry);
    }

    private MessageBookmarksSheet() {}

    public static void show(Context context, int account, long currentDialogId, JumpCallback onJump) {
        show(context, account, currentDialogId, onJump, null);
    }

    public static void show(
            Context context,
            int account,
            long currentDialogId,
            JumpCallback onJump,
            Runnable onMutated) {
        Activity activity = context instanceof Activity ? (Activity) context : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.BookmarksTitle),
                    null, 0.84f, 660).setFixedHeight(true);

            SimpleDateFormat sdf = new SimpleDateFormat("dd/MM HH:mm", Translator.getCurrentLocale());

            if (currentDialogId != 0L) {
                String[] tabs = {Translator.get(Keys.BookmarksThisChat), Translator.get(Keys.BookmarksAllChats)};
                UiBottomSheet.TabController tc = sheet.setupTabs(tabs, 0);
                final Runnable[] refreshBoth = new Runnable[1];
                refreshBoth[0] = () -> {
                    renderList(activity, p, mediumTf, rtl, sheet, tc.pages[0],
                            MessageBookmarksStore.getForChat(account, currentDialogId), sdf, onJump, refreshBoth[0], onMutated);
                    renderList(activity, p, mediumTf, rtl, sheet, tc.pages[1],
                            MessageBookmarksStore.getVisibleForAccount(account), sdf, onJump, refreshBoth[0], onMutated);
                };
                refreshBoth[0].run();
            } else {
                final Runnable[] refresh = new Runnable[1];
                refresh[0] = () -> renderList(activity, p, mediumTf, rtl, sheet, sheet.content,
                        MessageBookmarksStore.getVisibleForAccount(account), sdf, onJump, refresh[0], onMutated);
                refresh[0].run();
            }

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderList(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            UiBottomSheet sheet,
            LinearLayout host,
            List<BookmarkEntry> entries,
            SimpleDateFormat sdf,
            JumpCallback onJump,
            Runnable refresh,
            Runnable onMutated) {
        host.removeAllViews();
        if (entries == null || entries.isEmpty()) {
            LinearLayout emptyCard = UiSheetComponents.createCard(activity, p);
            int pad = UiSheetComponents.dp(activity, 20);
            emptyCard.setPadding(pad, pad, pad, pad);
            TextView tv = new TextView(activity);
            tv.setText(Translator.get(Keys.BookmarksEmpty));
            tv.setTextColor(p.textSecondary);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            tv.setGravity(Gravity.CENTER);
            emptyCard.addView(tv, UiSheetComponents.matchWrap());
            host.addView(emptyCard, UiSheetComponents.matchWrap());
            return;
        }

        LinearLayout card = UiSheetComponents.createCard(activity, p);
        for (int i = 0; i < entries.size(); i++) {
            final BookmarkEntry e = entries.get(i);
            if (i > 0) card.addView(UiSheetComponents.createDivider(activity, p));

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int padH = UiSheetComponents.dp(activity, 14);
            int padV = UiSheetComponents.dp(activity, 10);
            row.setPadding(padH, padV, padH, padV);
            row.setBackground(UiDesign.createRowRipple(p.ripple));

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);

            final String snippetLabel = !TextUtils.isEmpty(e.snippet) ? e.snippet : ("#" + e.messageId);
            TextView snippetTv = new TextView(activity);
            snippetTv.setText(snippetLabel);
            snippetTv.setTextColor(p.textPrimary);
            snippetTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            snippetTv.setTypeface(mediumTf);
            snippetTv.setMaxLines(2);
            snippetTv.setEllipsize(TextUtils.TruncateAt.END);
            snippetTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            snippetTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(snippetTv, UiSheetComponents.matchWrap());

            String meta = (!TextUtils.isEmpty(e.chatTitle) ? e.chatTitle + " \u00B7 " : "")
                    + "#" + e.messageId
                    + (e.savedAtMs > 0L ? " \u00B7 " + sdf.format(new Date(e.savedAtMs)) : "");
            TextView metaTv = new TextView(activity);
            metaTv.setText(meta);
            metaTv.setTextColor(p.textSecondary);
            metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            metaTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            metaTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(metaTv, UiSheetComponents.matchWrap());

            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            textLp.setMarginEnd(UiSheetComponents.dp(activity, 8));
            row.addView(textCol, textLp);

            TextView delBtn = new TextView(activity);
            delBtn.setText("\u00D7");
            delBtn.setTextColor(p.textMuted);
            delBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            delBtn.setGravity(Gravity.CENTER);
            int delSz = UiSheetComponents.dp(activity, 40);
            delBtn.setMinimumWidth(delSz);
            delBtn.setMinimumHeight(delSz);
            int delPad = UiSheetComponents.dp(activity, 8);
            delBtn.setPadding(delPad, delPad, delPad, delPad);
            delBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, delSz / 2f));
            UiDesign.attachPressScale(delBtn);
            delBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.MsgMenuRemoveBookmark))
                    .setMessage(snippetLabel)
                    .setPositiveButton(Translator.get(Keys.MsgMenuRemoveBookmark), () -> {
                        MessageBookmarksStore.remove(e.account, e.dialogId, e.messageId);
                        if (refresh != null) refresh.run();
                        if (onMutated != null) onMutated.run();
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show());
            row.addView(delBtn);

            row.setOnClickListener(v -> {
                sheet.dismiss();
                if (onJump != null) onJump.onJump(e);
            });
            card.addView(row, UiSheetComponents.matchWrap());
        }
        host.addView(card, UiSheetComponents.matchWrap());
    }
}
