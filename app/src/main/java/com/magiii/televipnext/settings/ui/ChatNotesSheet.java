package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.features.notes.ChatNotesHooks;
import com.magiii.televipnext.features.notes.ChatNotesProfileHook;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultModels.ChatNote;
import com.magiii.televipnext.virtuals.messenger.UserConfig;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Centralized manager bottom sheet for all Private Notes across chats:
 * live search, All/Pinned filter, "+ Add Note" via {@link UiChatPickerPage},
 * banner display switch, Open Chat, Edit, Copy, and Delete.
 */
final class ChatNotesSheet {

    private ChatNotesSheet() {}

    static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            int account = UserConfig.getSelectedAccount();
            Handler mainHandler = new Handler(Looper.getMainLooper());

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.PrivateChatNotes), 0.90f, 680);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            // 1. Show Pinned Banners Toggle Card
            LinearLayout bannerCard = new LinearLayout(activity);
            bannerCard.setOrientation(LinearLayout.HORIZONTAL);
            bannerCard.setGravity(Gravity.CENTER_VERTICAL);
            bannerCard.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            bannerCard.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12),
                    CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 12));

            LinearLayout btCol = new LinearLayout(activity);
            btCol.setOrientation(LinearLayout.VERTICAL);
            TextView btTitle = new TextView(activity);
            btTitle.setText(Translator.get(Keys.ChatNotesShowBanner));
            btTitle.setTextColor(p.textPrimary);
            btTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            btTitle.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            btTitle.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            btCol.addView(btTitle);

            TextView btDesc = new TextView(activity);
            btDesc.setText(Translator.get(Keys.ChatNotesShowBannerDesc));
            btDesc.setTextColor(p.textSecondary);
            btDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            btDesc.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            btDesc.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            btCol.addView(btDesc);

            UiDesign.PillSwitchView bannerSw = new UiDesign.PillSwitchView(
                    activity, ChatNotesHooks.isShowBannerEnabled(), p);
            LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            LinearLayout.LayoutParams bsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rtl) {
                bsLp.rightMargin = CreditsSheet.dp(activity, 12);
                bannerCard.addView(bannerSw, bsLp);
                bannerCard.addView(btCol, btLp);
            } else {
                btLp.rightMargin = CreditsSheet.dp(activity, 12);
                bannerCard.addView(btCol, btLp);
                bannerCard.addView(bannerSw, bsLp);
            }
            Runnable toggleBanner = () -> {
                boolean next = !ChatNotesHooks.isShowBannerEnabled();
                ChatNotesHooks.setShowBannerEnabled(next);
                bannerSw.setChecked(next, true);
            };
            bannerCard.setOnClickListener(v -> toggleBanner.run());
            bannerSw.setOnClickListener(v -> toggleBanner.run());
            content.addView(bannerCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // 2. Search Input + Filter Pills + Add Note Button
            EditText searchEt = new EditText(activity);
            searchEt.setHint(Translator.get(Keys.ChatNotesSearchHint));
            searchEt.setSingleLine(true);
            searchEt.setTextColor(p.textPrimary);
            searchEt.setHintTextColor(p.textSecondary);
            searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            searchEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
            searchEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            searchEt.setPadding(CreditsSheet.dp(activity, 14), CreditsSheet.dp(activity, 10),
                    CreditsSheet.dp(activity, 14), CreditsSheet.dp(activity, 10));
            searchEt.setBackground(UiDesign.createPillDrawable(p, CreditsSheet.dp(activity, 12)));
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = CreditsSheet.dp(activity, 12);
            content.addView(searchEt, sLp);

            LinearLayout bar = new LinearLayout(activity);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = CreditsSheet.dp(activity, 10);

            final boolean[] pinnedOnly = {false};
            TextView allChip = createChip(activity, mediumTf, Translator.get(Keys.ChatNotesFilterAll));
            TextView pinChip = createChip(activity, mediumTf, Translator.get(Keys.ChatNotesFilterPinned));
            TextView addBtn = createChip(activity, mediumTf, "+ " + Translator.get(Keys.ChatNotesAdd));
            GradientDrawable addBg = new GradientDrawable();
            addBg.setCornerRadius(CreditsSheet.dp(activity, 10));
            addBg.setColor(p.accentBlue);
            addBtn.setBackground(addBg);
            addBtn.setTextColor(Color.WHITE);

            LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            c1.rightMargin = CreditsSheet.dp(activity, 8);
            LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            View spacer = new View(activity);
            bar.addView(allChip, c1);
            bar.addView(pinChip, c2);
            bar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            bar.addView(addBtn);
            content.addView(bar, bLp);

            // 3. Notes List Container
            LinearLayout listContainer = new LinearLayout(activity);
            listContainer.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = CreditsSheet.dp(activity, 12);
            content.addView(listContainer, lLp);

            final Runnable[] reloadRef = new Runnable[1];
            Runnable updateChipStyles = () -> {
                styleFilterChip(activity, p, allChip, !pinnedOnly[0]);
                styleFilterChip(activity, p, pinChip, pinnedOnly[0]);
            };

            reloadRef[0] = () -> {
                String q = searchEt.getText() != null ? searchEt.getText().toString().trim() : "";
                boolean onlyPin = pinnedOnly[0];
                MessageStorage.getStorage().post(() -> {
                    VaultDatabase db = VaultDatabase.getInstance();
                    List<ChatNote> notes = db != null
                            ? db.listNotes(account, onlyPin, q)
                            : Collections.emptyList();
                    mainHandler.post(() -> {
                        if (activity.isFinishing()) return;
                        renderNotesList(activity, sheet, p, mediumTf, rtl, listContainer, notes, () -> {
                            reloadRef[0].run();
                            if (onChanged != null) onChanged.run();
                        });
                    });
                });
            };

            allChip.setOnClickListener(v -> {
                pinnedOnly[0] = false;
                updateChipStyles.run();
                reloadRef[0].run();
            });
            pinChip.setOnClickListener(v -> {
                pinnedOnly[0] = true;
                updateChipStyles.run();
                reloadRef[0].run();
            });

            addBtn.setOnClickListener(v -> {
                final Map<Long, String> picked = new LinkedHashMap<>();
                UiChatPickerPage.open(
                        activity, sheet, p, mediumTf, rtl,
                        Translator.get(Keys.ChatNotesAdd),
                        UiChatPickerPage.forMap(picked),
                        () -> {
                            if (picked.isEmpty()) return;
                            Map.Entry<Long, String> first = picked.entrySet().iterator().next();
                            ChatNoteEditorSheet.show(activity, account, first.getKey(), first.getValue(), () -> {
                                ChatNotesHooks.refreshAllBanners();
                                ChatNotesProfileHook.refreshVisibleProfiles();
                                reloadRef[0].run();
                                if (onChanged != null) onChanged.run();
                            });
                        });
            });

            searchEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    reloadRef[0].run();
                }
            });

            updateChipStyles.run();
            reloadRef[0].run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderNotesList(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout container,
            List<ChatNote> notes,
            Runnable onMutated) {
        container.removeAllViews();
        if (notes == null || notes.isEmpty()) {
            TextView emptyTv = new TextView(activity);
            emptyTv.setText(Translator.get(Keys.ChatNotesEmpty));
            emptyTv.setTextColor(p.textSecondary);
            emptyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            emptyTv.setGravity(Gravity.CENTER);
            emptyTv.setPadding(CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 28),
                    CreditsSheet.dp(activity, 16), CreditsSheet.dp(activity, 28));
            container.addView(emptyTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }

        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());
        Handler mainHandler = new Handler(Looper.getMainLooper());

        for (int i = 0; i < notes.size(); i++) {
            final ChatNote note = notes.get(i);
            LinearLayout card = new LinearLayout(activity);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(UiDesign.createCardDrawable(p, CreditsSheet.dp(activity, p.cardRadiusDp)));
            card.setPadding(CreditsSheet.dp(activity, 14), CreditsSheet.dp(activity, 12),
                    CreditsSheet.dp(activity, 14), CreditsSheet.dp(activity, 10));

            String headerTitle = (!note.dialogTitle.isEmpty() ? note.dialogTitle : ("Chat " + note.dialogId));
            if (note.pinned) headerTitle = "\uD83D\uDCCC " + headerTitle;

            TextView titleTv = new TextView(activity);
            titleTv.setText(headerTitle);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            titleTv.setTypeface(mediumTf);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            card.addView(titleTv);

            TextView bodyTv = new TextView(activity);
            bodyTv.setText(note.noteText);
            bodyTv.setTextColor(p.textSecondary);
            bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            bodyTv.setMaxLines(4);
            bodyTv.setEllipsize(TextUtils.TruncateAt.END);
            bodyTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            bodyTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyLp.topMargin = CreditsSheet.dp(activity, 4);
            card.addView(bodyTv, bodyLp);

            LinearLayout footer = new LinearLayout(activity);
            footer.setOrientation(LinearLayout.HORIZONTAL);
            footer.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            footLp.topMargin = CreditsSheet.dp(activity, 8);

            TextView dateTv = new TextView(activity);
            dateTv.setText(fmt.format(new Date(note.updatedAtMs)));
            dateTv.setTextColor(p.textSecondary);
            dateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            footer.addView(dateTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView openAction = createMiniTextAction(activity, mediumTf, Translator.get(Keys.ChatNoteOpenChat), p.accentBlue);
            openAction.setOnClickListener(v -> {
                sheet.dismiss();
                ChatNotesHooks.openChat(activity, note.dialogId);
            });
            footer.addView(openAction);

            TextView editAction = createMiniTextAction(activity, mediumTf, Translator.get(Keys.ChatNoteEdit), p.accentBlue);
            editAction.setOnClickListener(v -> ChatNoteEditorSheet.show(
                    activity, note.account, note.dialogId, note.dialogTitle, () -> {
                        ChatNotesHooks.refreshAllBanners();
                        ChatNotesProfileHook.refreshVisibleProfiles();
                        onMutated.run();
                    }));
            footer.addView(editAction);

            TextView copyAction = createMiniTextAction(activity, mediumTf, Translator.get(Keys.SafeLinkPreviewCopy), p.textSecondary);
            copyAction.setOnClickListener(v -> {
                try {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("private_note", note.noteText));
                    Toast.makeText(activity, Translator.get(Keys.ChatNoteCopied), Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {}
            });
            footer.addView(copyAction);

            TextView delAction = createMiniTextAction(activity, mediumTf, Translator.get(Keys.ChatNoteDelete), Color.rgb(229, 72, 77));
            delAction.setOnClickListener(v -> MessageStorage.getStorage().post(() -> {
                VaultDatabase db = VaultDatabase.getInstance();
                if (db != null) db.deleteNoteSync(note.account, note.dialogId);
                mainHandler.post(() -> {
                    ChatNotesHooks.refreshAllBanners();
                    ChatNotesProfileHook.refreshVisibleProfiles();
                    onMutated.run();
                });
            }));
            footer.addView(delAction);

            card.addView(footer, footLp);
            card.setOnClickListener(v -> ChatNoteEditorSheet.show(
                    activity, note.account, note.dialogId, note.dialogTitle, () -> {
                        ChatNotesHooks.refreshAllBanners();
                        ChatNotesProfileHook.refreshVisibleProfiles();
                        onMutated.run();
                    }));

            LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) cardLp.topMargin = CreditsSheet.dp(activity, 10);
            container.addView(card, cardLp);
        }
    }

    private static TextView createChip(Activity act, Typeface tf, String text) {
        TextView tv = new TextView(act);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTypeface(tf);
        tv.setPadding(CreditsSheet.dp(act, 12), CreditsSheet.dp(act, 7),
                CreditsSheet.dp(act, 12), CreditsSheet.dp(act, 7));
        return tv;
    }

    private static void styleFilterChip(Activity act, UiDesign.Palette p, TextView chip, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(CreditsSheet.dp(act, 10));
        bg.setColor(active ? p.accentBlue : p.accentSoft);
        chip.setBackground(bg);
        chip.setTextColor(active ? Color.WHITE : p.textPrimary);
    }

    private static TextView createMiniTextAction(Activity act, Typeface tf, String text, int color) {
        TextView tv = new TextView(act);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(tf);
        tv.setPadding(CreditsSheet.dp(act, 8), CreditsSheet.dp(act, 4),
                CreditsSheet.dp(act, 4), CreditsSheet.dp(act, 4));
        return tv;
    }
}
