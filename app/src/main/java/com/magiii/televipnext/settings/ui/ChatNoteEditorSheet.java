package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.vault.VaultBackupCodec;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultModels.ChatNote;
import com.magiii.televipnext.virtuals.actionbar.Theme;

/**
 * Bottom sheet editor for creating, editing, pinning, copying, or deleting a Private Note
 * associated with a specific Telegram chat.
 */
public final class ChatNoteEditorSheet {

    private ChatNoteEditorSheet() {}

    public static void show(
            Context ctx,
            int account,
            long dialogId,
            String dialogTitle,
            Runnable onSaved) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing() || dialogId == 0L) return;

        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            boolean rtl = Translator.isRtl();
            Handler mainHandler = new Handler(Looper.getMainLooper());

            ChatNote existing = VaultDatabase.getNoteFast(account, dialogId);
            String cleanTitle = (dialogTitle != null && !dialogTitle.trim().isEmpty())
                    ? dialogTitle.trim()
                    : (existing != null && !existing.dialogTitle.isEmpty()
                            ? existing.dialogTitle : ("Chat " + dialogId));

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.PrivateChatNote), 0.85f, 640);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;

            // Chat subtitle header
            TextView chatSub = new TextView(activity);
            chatSub.setText(cleanTitle);
            chatSub.setTextColor(p.tokens.accentText);
            chatSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            chatSub.setTypeface(mediumTf);
            chatSub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            chatSub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.bottomMargin = UiSheetComponents.dp(activity, 10);
            content.addView(chatSub, subLp);

            // Note Editor Card
            LinearLayout editorCard = new LinearLayout(activity);
            editorCard.setOrientation(LinearLayout.VERTICAL);
            editorCard.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
            editorCard.setClipToOutline(true);
            editorCard.setPadding(UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 10));

            EditText noteEt = new EditText(activity);
            noteEt.setHint(Translator.get(Keys.ChatNoteHint));
            noteEt.setText(existing != null ? existing.noteText : "");
            noteEt.setTextColor(p.textPrimary);
            noteEt.setHintTextColor(p.textSecondary);
            noteEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            noteEt.setBackground(null);
            noteEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            noteEt.setMinLines(4);
            noteEt.setMaxLines(10);
            noteEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP);
            noteEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            noteEt.setFilters(new InputFilter[]{new InputFilter.LengthFilter(VaultBackupCodec.MAX_CHAT_NOTE_LENGTH)});
            noteEt.setOnTouchListener((v, event) -> {
                if (v.getParent() != null) {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                    } else if (v.canScrollVertically(-1) || v.canScrollVertically(1)) {
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                }
                return false;
            });
            editorCard.addView(noteEt, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView counterTv = new TextView(activity);
            counterTv.setTextColor(p.textSecondary);
            counterTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            counterTv.setGravity(rtl ? Gravity.LEFT : Gravity.RIGHT);
            counterTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            counterTv.setText((existing != null ? existing.noteText.length() : 0) + " / " + VaultBackupCodec.MAX_CHAT_NOTE_LENGTH);
            LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cntLp.topMargin = CreditsSheet.dp(activity, 4);
            editorCard.addView(counterTv, cntLp);

            noteEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    counterTv.setText((s != null ? s.length() : 0) + " / " + VaultBackupCodec.MAX_CHAT_NOTE_LENGTH);
                }
            });

            content.addView(editorCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // Pin Banner Toggle Card
            final boolean[] pinned = {existing != null && existing.pinned};
            LinearLayout pinCard = UiSheetComponents.createCard(activity, p);
            UiSheetComponents.addToggleRow(activity, p, mediumTf, rtl, pinCard,
                    Translator.get(Keys.ChatNotePinBanner), Translator.get(Keys.ChatNotePinBannerDesc),
                    () -> pinned[0], v -> pinned[0] = v, null, false);
            content.addView(pinCard, UiSheetComponents.topMarginLp(activity, 12));

            // Privacy hint
            TextView privHint = new TextView(activity);
            privHint.setText(Translator.get(Keys.ChatNotePrivacyHint));
            privHint.setTextColor(p.textSecondary);
            privHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            privHint.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            privHint.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            phLp.topMargin = CreditsSheet.dp(activity, 8);
            phLp.leftMargin = CreditsSheet.dp(activity, 4);
            phLp.rightMargin = CreditsSheet.dp(activity, 4);
            content.addView(privHint, phLp);

            // Action Buttons Row (Save / Copy / Delete)
            LinearLayout actions = new LinearLayout(activity);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actLp.topMargin = UiSheetComponents.dp(activity, 14);

            final boolean[] busy = {false};
            final TextView[] delBtnRef = new TextView[1];
            final TextView saveBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                    Translator.get(Keys.ChatNoteSave), UiSheetComponents.BUTTON_PRIMARY);

            Runnable lockButtons = () -> {
                busy[0] = true;
                saveBtn.setEnabled(false);
                saveBtn.setAlpha(0.55f);
                if (delBtnRef[0] != null) {
                    delBtnRef[0].setEnabled(false);
                    delBtnRef[0].setAlpha(0.55f);
                }
            };

            Runnable runDelete = () -> {
                if (busy[0]) return;
                lockButtons.run();
                MessageStorage.getStorage().post(() -> {
                    VaultDatabase db = VaultDatabase.getInstance();
                    if (db != null) db.deleteNoteSync(account, dialogId);
                    mainHandler.post(() -> {
                        sheet.dismiss();
                        if (!activity.isFinishing()) {
                            Toast.makeText(activity, Translator.get(Keys.ChatNoteDeleted), Toast.LENGTH_SHORT).show();
                        }
                        if (onSaved != null) onSaved.run();
                    });
                });
            };

            saveBtn.setOnClickListener(v -> {
                if (busy[0]) return;
                String text = noteEt.getText() != null ? noteEt.getText().toString().trim() : "";
                if (text.isEmpty()) {
                    if (existing != null) {
                        new UiDialog.Builder(activity)
                                .setTitle(Translator.get(Keys.ChatNoteDelete))
                                .setMessage(cleanTitle)
                                .setPositiveButton(Translator.get(Keys.ChatNoteDelete), runDelete)
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .show();
                    } else {
                        sheet.dismiss();
                    }
                    return;
                }
                lockButtons.run();
                long now = System.currentTimeMillis();
                long created = existing != null && existing.createdAtMs > 0L ? existing.createdAtMs : now;
                ChatNote updated = new ChatNote(account, dialogId, cleanTitle, text, pinned[0], created, now);
                MessageStorage.getStorage().post(() -> {
                    VaultDatabase db = VaultDatabase.getInstance();
                    if (db != null) {
                        db.saveNoteSync(updated);
                    }
                    mainHandler.post(() -> {
                        sheet.dismiss();
                        if (!activity.isFinishing()) {
                            Toast.makeText(activity, Translator.get(Keys.ChatNoteSaved), Toast.LENGTH_SHORT).show();
                        }
                        if (onSaved != null) onSaved.run();
                    });
                });
            });

            if (existing != null) {
                TextView copyBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                        Translator.get(Keys.SafeLinkPreviewCopy), UiSheetComponents.BUTTON_SECONDARY);
                copyBtn.setOnClickListener(v -> {
                    String txt = noteEt.getText() != null ? noteEt.getText().toString().trim() : "";
                    if (!txt.isEmpty()) {
                        try {
                            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("private_note", txt));
                            Toast.makeText(activity, Translator.get(Keys.ChatNoteCopied), Toast.LENGTH_SHORT).show();
                        } catch (Throwable ignored) {}
                    }
                });

                TextView delBtn = UiSheetComponents.createActionButton(activity, p, mediumTf,
                        Translator.get(Keys.ChatNoteDelete), UiSheetComponents.BUTTON_DANGER);
                delBtnRef[0] = delBtn;
                delBtn.setOnClickListener(v -> {
                    if (busy[0]) return;
                    new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.ChatNoteDelete))
                            .setMessage(cleanTitle)
                            .setPositiveButton(Translator.get(Keys.ChatNoteDelete), runDelete)
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show();
                });

                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                dlp.setMarginEnd(UiSheetComponents.dp(activity, 8));
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                clp.setMarginEnd(UiSheetComponents.dp(activity, 8));
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
                actions.addView(delBtn, dlp);
                actions.addView(copyBtn, clp);
                actions.addView(saveBtn, slp);
            } else {
                saveBtn.setMinimumHeight(UiSheetComponents.dp(activity, 44));
                actions.addView(saveBtn, UiSheetComponents.matchWrap());
            }
            content.addView(actions, actLp);

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }
}
