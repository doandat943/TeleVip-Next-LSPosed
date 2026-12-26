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

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.BookmarkEntry;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * Bottom sheet displaying reading checkpoints ("Read up to here") and bookmarked messages
 * for the active chat/topic or across all chats, with swipeable fixed-height tabs,
 * 1-tap jump to message, and quick deletion.
 */
public final class MessageBookmarksSheet {

    public interface JumpCallback {
        void onJump(BookmarkEntry entry, boolean readingCheckpoint);
    }

    private MessageBookmarksSheet() {}

    public static void show(
            Context context,
            int account,
            long currentDialogId,
            long currentTopicId,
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
                    Translator.get(Keys.Bookmarks),
                    null, 0.84f, 660).setFixedHeight(true);

            SimpleDateFormat sdf = new SimpleDateFormat("dd/MM HH:mm", Translator.getCurrentLocale());

            if (currentDialogId != 0L) {
                String[] tabs = {Translator.get(Keys.BookmarksThisChat), Translator.get(Keys.BookmarksAllChats)};
                UiBottomSheet.TabController tc = sheet.setupTabs(tabs, 0);
                final Runnable[] refreshBoth = new Runnable[1];
                refreshBoth[0] = () -> {
                    ReadingCheckpoint chatCp = MessageBookmarksStore.getCheckpoint(account, currentDialogId, currentTopicId);
                    List<ReadingCheckpoint> chatCps = chatCp != null
                            ? Collections.singletonList(chatCp) : Collections.emptyList();
                    renderTab(activity, p, mediumTf, rtl, sheet, tc.pages[0],
                            account, false,
                            chatCps,
                            MessageBookmarksStore.getForChat(account, currentDialogId, currentTopicId),
                            sdf, onJump, refreshBoth[0], onMutated);
                    renderTab(activity, p, mediumTf, rtl, sheet, tc.pages[1],
                            account, true,
                            MessageBookmarksStore.getVisibleCheckpointsForAccount(account),
                            MessageBookmarksStore.getVisibleForAccount(account),
                            sdf, onJump, refreshBoth[0], onMutated);
                };
                refreshBoth[0].run();
            } else {
                final Runnable[] refresh = new Runnable[1];
                refresh[0] = () -> renderTab(activity, p, mediumTf, rtl, sheet, sheet.content,
                        account, true,
                        MessageBookmarksStore.getVisibleCheckpointsForAccount(account),
                        MessageBookmarksStore.getVisibleForAccount(account),
                        sdf, onJump, refresh[0], onMutated);
                refresh[0].run();
            }

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderTab(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            UiBottomSheet sheet,
            LinearLayout host,
            int account,
            boolean isAllChatsView,
            List<ReadingCheckpoint> checkpoints,
            List<BookmarkEntry> entries,
            SimpleDateFormat sdf,
            JumpCallback onJump,
            Runnable refresh,
            Runnable onMutated) {
        host.removeAllViews();
        boolean hasCheckpoints = checkpoints != null && !checkpoints.isEmpty();
        boolean hasEntries = entries != null && !entries.isEmpty();

        if (!hasCheckpoints && !hasEntries) {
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

        if (hasCheckpoints) {
            LinearLayout cpCard = UiSheetComponents.createCard(activity, p);
            cpCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf,
                    Translator.get(Keys.ReadingCheckpointSection),
                    0xFF0EA5E9, UiVectorIcons.ICON_MESSAGES), UiSheetComponents.matchWrap());
            for (int i = 0; i < checkpoints.size(); i++) {
                final ReadingCheckpoint cp = checkpoints.get(i);
                cpCard.addView(UiSheetComponents.createDivider(activity, p));
                final String snippetLabel = !TextUtils.isEmpty(cp.snippet) ? cp.snippet : ("#" + cp.messageId);
                String meta = Translator.get(Keys.ReadingCheckpointDivider)
                        + (!TextUtils.isEmpty(cp.chatTitle) ? " \u00B7 " + cp.chatTitle : "")
                        + " \u00B7 #" + cp.messageId
                        + (cp.savedAtMs > 0L ? " \u00B7 " + sdf.format(new Date(cp.savedAtMs)) : "");

                LinearLayout row = buildEntryRow(activity, p, mediumTf, rtl, snippetLabel, meta, true,
                        () -> {
                            sheet.dismiss();
                            if (onJump != null) {
                                onJump.onJump(new BookmarkEntry(
                                        cp.account, cp.dialogId, cp.topicId, cp.messageId,
                                        cp.chatTitle, "", cp.snippet, cp.savedAtMs), true);
                            }
                        },
                        () -> new UiDialog.Builder(activity)
                                .setTitle(Translator.get(Keys.MsgMenuRemoveReadingCheckpoint))
                                .setMessage(snippetLabel)
                                .setPositiveButton(Translator.get(Keys.MsgMenuRemoveReadingCheckpoint), () -> {
                                    MessageBookmarksStore.clearCheckpoint(cp.account, cp.dialogId, cp.topicId);
                                    ReadingCheckpointRenderer.notifyCheckpointChanged(cp.account, cp.dialogId, cp.topicId);
                                    if (refresh != null) refresh.run();
                                    if (onMutated != null) onMutated.run();
                                })
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .show());
                cpCard.addView(row, UiSheetComponents.matchWrap());
            }
            LinearLayout.LayoutParams cpLp = UiSheetComponents.matchWrap();
            if (hasEntries) {
                cpLp.bottomMargin = UiSheetComponents.dp(activity, 12);
            }
            host.addView(cpCard, cpLp);
        }

        if (hasEntries) {
            LinearLayout card = UiSheetComponents.createCard(activity, p);
            if (hasCheckpoints) {
                card.addView(UiSheetComponents.createSectionHeaderRow(
                        activity, p, mediumTf,
                        Translator.get(Keys.Bookmarks),
                        0xFFEC4899, UiVectorIcons.ICON_MESSAGES), UiSheetComponents.matchWrap());
            }
            for (int i = 0; i < entries.size(); i++) {
                final BookmarkEntry e = entries.get(i);
                if (i > 0 || hasCheckpoints) card.addView(UiSheetComponents.createDivider(activity, p));
                final String snippetLabel = !TextUtils.isEmpty(e.snippet) ? e.snippet : ("#" + e.messageId);
                String meta = (!TextUtils.isEmpty(e.chatTitle) ? e.chatTitle + " \u00B7 " : "")
                        + "#" + e.messageId
                        + (e.savedAtMs > 0L ? " \u00B7 " + sdf.format(new Date(e.savedAtMs)) : "");

                LinearLayout row = buildEntryRow(activity, p, mediumTf, rtl, snippetLabel, meta, false,
                        () -> {
                            sheet.dismiss();
                            if (onJump != null) onJump.onJump(e, false);
                        },
                        () -> new UiDialog.Builder(activity)
                                .setTitle(Translator.get(Keys.MsgMenuRemoveBookmark))
                                .setMessage(snippetLabel)
                                .setPositiveButton(Translator.get(Keys.MsgMenuRemoveBookmark), () -> {
                                    MessageBookmarksStore.remove(e.account, e.dialogId, e.messageId);
                                    if (refresh != null) refresh.run();
                                    if (onMutated != null) onMutated.run();
                                })
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .show());
                card.addView(row, UiSheetComponents.matchWrap());
            }
            host.addView(card, UiSheetComponents.matchWrap());
        }

        if (isAllChatsView && (hasCheckpoints || hasEntries)) {
            int totalCount = (checkpoints != null ? checkpoints.size() : 0)
                    + (entries != null ? entries.size() : 0);
            LinearLayout clearCard = UiSheetComponents.createCard(activity, p);
            UiSheetComponents.addActionRow(
                    activity, p, mediumTf, rtl, clearCard,
                    Translator.get(Keys.BookmarksClearAll),
                    p.tokens.dangerRed,
                    false,
                    () -> new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.BookmarksClearAll))
                            .setMessage(Translator.get(Keys.CommonCountBadge,
                                    Translator.get(Keys.Bookmarks), totalCount))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                MessageBookmarksStore.clearAll();
                                ReadingCheckpointRenderer.notifyCheckpointChanged(account, 0L, 0L);
                                if (refresh != null) refresh.run();
                                if (onMutated != null) onMutated.run();
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show());
            host.addView(clearCard, UiSheetComponents.topMarginLp(activity, 12));
        }
    }

    private static LinearLayout buildEntryRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            String snippetLabel,
            String meta,
            boolean accentMeta,
            Runnable onTap,
            Runnable onDelete) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padH = UiSheetComponents.dp(activity, 14);
        int padV = UiSheetComponents.dp(activity, 10);
        row.setPadding(padH, padV, padH, padV);
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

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

        TextView metaTv = new TextView(activity);
        metaTv.setText(meta);
        metaTv.setTextColor(accentMeta ? p.tokens.accentText : p.textSecondary);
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
        delBtn.setOnClickListener(v -> onDelete.run());
        row.addView(delBtn);

        row.setOnClickListener(v -> onTap.run());
        return row;
    }
}
