package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.messages.MessageBookmarksStore;
import com.magiii.televipnext.features.messages.MessageBookmarksStore.BookmarkEntry;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.virtuals.actionbar.Theme;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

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
        Activity activity = context instanceof Activity ? (Activity) context : null;
        if (activity == null || activity.isFinishing()) return;

        UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
        Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);

        UiBottomSheet sheet = UiBottomSheet.create(
                activity, p, mediumTf,
                Translator.get(Keys.BookmarksTitle),
                null, 0.84f, 660).setFixedHeight(true);

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault());

        if (currentDialogId != 0L) {
            String[] tabs = {Translator.get(Keys.BookmarksThisChat), Translator.get(Keys.BookmarksAllChats)};
            UiBottomSheet.TabController tc = sheet.setupTabs(tabs, 0);
            final Runnable[] refreshBoth = new Runnable[1];
            refreshBoth[0] = () -> {
                renderList(activity, p, mediumTf, sheet, tc.pages[0],
                        MessageBookmarksStore.getForChat(account, currentDialogId), sdf, onJump, refreshBoth[0]);
                renderList(activity, p, mediumTf, sheet, tc.pages[1],
                        MessageBookmarksStore.getForAccount(account), sdf, onJump, refreshBoth[0]);
            };
            refreshBoth[0].run();
        } else {
            final Runnable[] refresh = new Runnable[1];
            refresh[0] = () -> renderList(activity, p, mediumTf, sheet, sheet.content,
                    MessageBookmarksStore.getForAccount(account), sdf, onJump, refresh[0]);
            refresh[0].run();
        }

        sheet.present(p.light);
    }

    private static void renderList(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            UiBottomSheet sheet,
            LinearLayout host,
            List<BookmarkEntry> entries,
            SimpleDateFormat sdf,
            JumpCallback onJump,
            Runnable refresh) {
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
            int padV = UiSheetComponents.dp(activity, 11);
            row.setPadding(padH, padV, padH, padV);
            row.setBackground(UiDesign.createPillRippleOverlay(p.ripple, 0f));

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);

            TextView snippetTv = new TextView(activity);
            snippetTv.setText(!TextUtils.isEmpty(e.snippet) ? e.snippet : ("#" + e.messageId));
            snippetTv.setTextColor(p.textPrimary);
            snippetTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            snippetTv.setTypeface(mediumTf);
            snippetTv.setMaxLines(2);
            snippetTv.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(snippetTv);

            String meta = (!TextUtils.isEmpty(e.chatTitle) ? e.chatTitle + " · " : "")
                    + "#" + e.messageId
                    + (e.savedAtMs > 0L ? " · " + sdf.format(new Date(e.savedAtMs)) : "");
            TextView metaTv = new TextView(activity);
            metaTv.setText(meta);
            metaTv.setTextColor(p.textSecondary);
            metaTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            textCol.addView(metaTv);

            row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView delBtn = new TextView(activity);
            delBtn.setText("×");
            delBtn.setTextColor(p.textMuted);
            delBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f);
            delBtn.setPadding(UiSheetComponents.dp(activity, 10), UiSheetComponents.dp(activity, 4),
                    UiSheetComponents.dp(activity, 4), UiSheetComponents.dp(activity, 4));
            delBtn.setOnClickListener(v -> {
                MessageBookmarksStore.remove(e.account, e.dialogId, e.messageId);
                if (refresh != null) refresh.run();
            });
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
