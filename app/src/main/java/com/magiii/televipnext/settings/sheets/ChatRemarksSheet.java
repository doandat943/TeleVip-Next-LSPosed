package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.features.ui.remarks.ChatRemarkEditorSheet;
import com.magiii.televipnext.features.ui.remarks.ChatRemarksConfig;
import com.magiii.televipnext.features.ui.remarks.ChatRemarksHooks;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Appearance settings sheet for managing Local Chat Remarks (custom local display names
 * for channels, groups, and chats).
 */
public final class ChatRemarksSheet {

    private static final UiOptionSpec OPT_ENABLE =
            UiOptionSpec.of("Enable", Keys.ChatRemarks, Keys.ChatRemarksDesc);
    private static final UiOptionSpec OPT_SHOW_ORIGINAL =
            UiOptionSpec.of("ShowOriginal", Keys.ChatRemarksShowOriginal, Keys.ChatRemarksShowOriginalDesc);
    private static final UiOptionSpec OPT_ADD =
            UiOptionSpec.of("AddRemark", Keys.ChatRemarksAdd);
    private static final UiOptionSpec OPT_CLEAR_ALL =
            UiOptionSpec.of("ClearAll", Keys.ChatRemarksClearAll);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.ChatRemarks, UiSheetSpec.TAB_APPEARANCE, Keys.DisplayFormattingSettings)
            .keywords("local chat remarks aliases nicknames rename groups channels custom display names")
            .options(
                    OPT_ENABLE,
                    OPT_SHOW_ORIGINAL,
                    OPT_ADD,
                    OPT_CLEAR_ALL)
            .build();

    private ChatRemarksSheet() {}

    public static int getVisibleRemarksCount() {
        return getVisibleRemarksCount(UserConfig.getSelectedAccount());
    }

    public static int getVisibleRemarksCount(int account) {
        Map<Long, String> all = ChatRemarksConfig.getRemarksForAccount(account);
        if (all.isEmpty()) return 0;
        int count = 0;
        for (Long did : all.keySet()) {
            if (did != null && did != 0L && !PrivacyContext.isConcealedDialog(account, did)) {
                count++;
            }
        }
        return count;
    }

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final boolean rtl = Translator.isRtl();
            final int account = UserConfig.getSelectedAccount();
            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ChatRemarks),
                    Translator.get(Keys.ChatRemarkOnlyVisibleToYou), 0.88f, 640);
            sheet.enableKeyboardInsets();
            final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            final LinearLayout content = sheet.content;

            // Card 1: Master enable + Show original name toggle
            LinearLayout optsCard = ui.card();
            ui.toggle(optsCard, OPT_ENABLE, ChatRemarksConfig::isEnabled, enabled -> {
                ChatRemarksConfig.setEnabled(enabled);
                if (enabled) ChatRemarksHooks.init();
                ChatRemarksHooks.refreshLiveViews();
            }, onChanged, false);
            ui.toggle(optsCard, OPT_SHOW_ORIGINAL, ChatRemarksConfig::isShowOriginalEnabled, showOrig -> {
                ChatRemarksConfig.setShowOriginalEnabled(showOrig);
                ChatRemarksHooks.refreshLiveViews();
            }, onChanged, true);
            content.addView(optsCard, UiSheetComponents.matchWrap());

            // Card 2: Managed remarks list + search + Add / Clear All
            final LinearLayout listCard = ui.card();
            final String[] filterQuery = {""};
            final Runnable[] rebuildList = new Runnable[1];
            rebuildList[0] = () -> {
                listCard.removeAllViews();
                Map<Long, String> all = ChatRemarksConfig.getRemarksForAccount(account);
                List<Map.Entry<Long, String>> visible = new ArrayList<>();
                for (Map.Entry<Long, String> e : all.entrySet()) {
                    if (e.getKey() != null && e.getKey() != 0L
                            && !PrivacyContext.isConcealedDialog(account, e.getKey())) {
                        visible.add(e);
                    }
                }

                LinearLayout headerBody = new LinearLayout(activity);
                headerBody.setOrientation(LinearLayout.VERTICAL);
                int padH = UiSheetComponents.dp(activity, 14);
                int padV = UiSheetComponents.dp(activity, 12);
                headerBody.setPadding(padH, padV, padH, padV);

                TextView addBtn = UiSheetComponents.createActionButton(
                        activity, p, mediumTf, Translator.get(Keys.ChatRemarksAdd), UiSheetComponents.BUTTON_PRIMARY);
                addBtn.setOnClickListener(v -> openChatPickerForNewRemark(
                        activity, sheet, p, mediumTf, rtl, account, () -> {
                            rebuildList[0].run();
                            if (onChanged != null) onChanged.run();
                        }));
                ui.bind(addBtn, OPT_ADD);
                headerBody.addView(addBtn, UiSheetComponents.matchWrap());

                if (visible.size() >= 4) {
                    EditText searchInput = UiSheetComponents.createInput(
                            activity, p, rtl, Translator.get(Keys.ChatRemarksSearchHint));
                    searchInput.setSingleLine(true);
                    if (!filterQuery[0].isEmpty()) {
                        searchInput.setText(filterQuery[0]);
                        searchInput.setSelection(filterQuery[0].length());
                    }
                    headerBody.addView(searchInput, UiSheetComponents.topMarginLp(activity, 10));

                    final LinearLayout rowsHost = new LinearLayout(activity);
                    rowsHost.setOrientation(LinearLayout.VERTICAL);
                    headerBody.addView(rowsHost, UiSheetComponents.topMarginLp(activity, 8));

                    Runnable renderFiltered = () -> renderRemarkRows(
                            activity, p, mediumTf, rtl, account, rowsHost, visible, filterQuery[0], () -> {
                                rebuildList[0].run();
                                if (onChanged != null) onChanged.run();
                            });
                    renderFiltered.run();

                    searchInput.addTextChangedListener(new TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                        @Override public void afterTextChanged(Editable s) {
                            filterQuery[0] = s != null ? s.toString() : "";
                            renderFiltered.run();
                        }
                    });
                } else {
                    LinearLayout rowsHost = new LinearLayout(activity);
                    rowsHost.setOrientation(LinearLayout.VERTICAL);
                    headerBody.addView(rowsHost, UiSheetComponents.topMarginLp(activity, 8));
                    renderRemarkRows(activity, p, mediumTf, rtl, account, rowsHost, visible, "", () -> {
                        rebuildList[0].run();
                        if (onChanged != null) onChanged.run();
                    });
                }

                if (!visible.isEmpty()) {
                    TextView clearBtn = UiSheetComponents.createActionButton(
                            activity, p, mediumTf, Translator.get(Keys.ChatRemarksClearAll),
                            UiSheetComponents.BUTTON_DANGER);
                    clearBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                            .setTitle(Translator.get(Keys.ChatRemarksClearAll))
                            .setMessage(Translator.get(Keys.ChatRemarksClearAllConfirm))
                            .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                                ChatRemarksConfig.clearAllRemarks(account);
                                ChatRemarksHooks.refreshForDialog(account, 0L);
                                rebuildList[0].run();
                                if (onChanged != null) onChanged.run();
                                sheet.showToast(Translator.get(Keys.Done));
                            })
                            .setNegativeButton(Translator.get(Keys.Cancel), null)
                            .show());
                    ui.bind(clearBtn, OPT_CLEAR_ALL);
                    headerBody.addView(clearBtn, UiSheetComponents.topMarginLp(activity, 12));
                }

                listCard.addView(headerBody, UiSheetComponents.matchWrap());
            };
            rebuildList[0].run();
            content.addView(listCard, UiSheetComponents.topMarginLp(activity, 12));

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void renderRemarkRows(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int account,
            LinearLayout container,
            List<Map.Entry<Long, String>> entries,
            String query,
            Runnable onMutated) {
        container.removeAllViews();
        String normQ = ChatRemarksConfig.normalizeForSearch(query);
        int shown = 0;

        for (Map.Entry<Long, String> entry : entries) {
            final long did = entry.getKey();
            final String remark = entry.getValue();
            String orig = LocalDialogCatalog.resolvePeerTitle(account, did);
            String safeOrig = (orig != null && !orig.trim().isEmpty()) ? orig.trim() : String.valueOf(did);

            if (!normQ.isEmpty()) {
                boolean hitRemark = ChatRemarksConfig.normalizeForSearch(remark).contains(normQ);
                boolean hitOrig = ChatRemarksConfig.normalizeForSearch(safeOrig).contains(normQ);
                if (!hitRemark && !hitOrig) continue;
            }

            if (shown > 0) {
                container.addView(UiSheetComponents.createDivider(activity, p), UiSheetComponents.matchWrap());
            }
            shown++;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int padV = UiSheetComponents.dp(activity, 10);
            row.setPadding(0, padV, 0, padV);
            row.setOnClickListener(v -> ChatRemarkEditorSheet.show(null, account, did, onMutated));

            LinearLayout textCol = new LinearLayout(activity);
            textCol.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams textColLp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (rtl) {
                textColLp.leftMargin = UiSheetComponents.dp(activity, 10);
            } else {
                textColLp.rightMargin = UiSheetComponents.dp(activity, 10);
            }

            TextView titleTv = new TextView(activity);
            titleTv.setText(remark);
            titleTv.setTypeface(mediumTf);
            titleTv.setTextColor(p.textPrimary);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(titleTv, UiSheetComponents.matchWrap());

            TextView subTv = new TextView(activity);
            subTv.setText(Translator.get(Keys.ChatRemarkOriginalName, safeOrig));
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setSingleLine(true);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            textCol.addView(subTv, UiSheetComponents.topMarginLp(activity, 2));

            TextView removeChip = UiSheetComponents.createCompactChip(
                    activity, p, mediumTf, Translator.get(Keys.ClearAction), false);
            removeChip.setOnClickListener(v -> {
                ChatRemarksConfig.clearRemark(account, did);
                ChatRemarksHooks.refreshForDialog(account, did);
                if (onMutated != null) onMutated.run();
            });

            if (rtl) {
                row.addView(removeChip);
                row.addView(textCol, textColLp);
            } else {
                row.addView(textCol, textColLp);
                row.addView(removeChip);
            }
            container.addView(row, UiSheetComponents.matchWrap());
        }

        if (shown == 0) {
            TextView empty = new TextView(activity);
            empty.setText(Translator.get(Keys.ChatRemarksEmpty));
            empty.setTextColor(p.textSecondary);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            empty.setLineSpacing(UiSheetComponents.dp(activity, 3f), 1.0f);
            empty.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            empty.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            int padV = UiSheetComponents.dp(activity, 8);
            empty.setPadding(0, padV, 0, padV);
            container.addView(empty, UiSheetComponents.matchWrap());
        }
    }

    private static void openChatPickerForNewRemark(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int account,
            Runnable onMutated) {
        final Map<Long, String> existing = new LinkedHashMap<>();
        for (Map.Entry<Long, String> e : ChatRemarksConfig.getRemarksForAccount(account).entrySet()) {
            if (e.getKey() != null && e.getKey() != 0L
                    && !PrivacyContext.isConcealedDialog(account, e.getKey())) {
                existing.put(e.getKey(), UiChatPickerPage.resolveChatDisplayName(e.getKey(), null));
            }
        }

        UiChatPickerPage.SelectionAdapter adapter = new UiChatPickerPage.SelectionAdapter() {
            @Override public Map<Long, String> getSelectedSnapshot() { return new LinkedHashMap<>(existing); }
            @Override public boolean isSelected(long dialogId) { return existing.containsKey(dialogId); }
            @Override public void setSelected(long dialogId, String title, boolean selected) {
                if (dialogId == 0L) return;
                sheet.popPageThen(() -> ChatRemarkEditorSheet.show(null, account, dialogId, onMutated));
            }
        };

        UiChatPickerPage.open(
                activity, sheet, p, mediumTf, rtl,
                account,
                Translator.get(Keys.ChatRemarksAdd),
                adapter,
                null);
    }
}
