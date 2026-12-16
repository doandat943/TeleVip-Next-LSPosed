package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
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
import com.magiii.televipnext.features.chats.automation.SpecialContactsHooks;
import com.magiii.televipnext.features.chats.automation.SpecialContactsStore;
import com.magiii.televipnext.telegram.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Privacy bottom sheet for tracking profile/status changes of selected Special Contacts.
 */
public final class SpecialContactsSheet {

    private static final UiOptionSpec OPT_TRACK =
            UiOptionSpec.of("Track", Keys.SpecialContactsTrack);
    private static final UiOptionSpec OPT_CLEAR_LOG =
            UiOptionSpec.of("ClearLog", Keys.SpecialContactsClearLog);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
            Keys.SpecialContacts, UiSheetSpec.TAB_PRIVACY, Keys.PrivacyProtectionSettings)
            .keywords("special contacts tracker monitor online status username profile changes")
            .options(
                    OPT_TRACK,
                    OPT_CLEAR_LOG)
            .build();

    private SpecialContactsSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.SpecialContacts), 0.88f, 640);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            LinearLayout trackerCard = ui.card();
            final TextView[] countPillRef = new TextView[1];
            countPillRef[0] = ui.valueText(
                    trackerCard,
                    OPT_TRACK.id,
                    Translator.get(OPT_TRACK.titleKey),
                    Translator.get(Keys.SpecialContactsDesc),
                    formatPillCount(getVisibleSpecialContactsCount()),
                    () -> pickSpecialContact(activity, sheet, p, mediumTf, rtl, countPillRef[0], onChanged),
                    true);
            content.addView(trackerCard, UiSheetComponents.matchWrap());

            LinearLayout historyCard = ui.card();
            LinearLayout body = new LinearLayout(activity);
            body.setOrientation(LinearLayout.VERTICAL);
            int pad = UiSheetComponents.dp(activity, 14);
            body.setPadding(pad, pad, pad, pad);

            List<SpecialContactsStore.ChangeEvent> rawEvents = SpecialContactsStore.getRecentEvents();
            int acc = UserConfig.getSelectedAccount();
            List<SpecialContactsStore.ChangeEvent> events = new ArrayList<>(rawEvents.size());
            for (SpecialContactsStore.ChangeEvent ev : rawEvents) {
                if (ev != null && !PrivacyContext.isConcealedDialog(acc, ev.userId)) {
                    events.add(ev);
                }
            }

            TextView logTv = new TextView(activity);
            logTv.setTextColor(p.textSecondary);
            logTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            logTv.setLineSpacing(UiSheetComponents.dp(activity, 3f), 1.0f);
            logTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            logTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            if (events.isEmpty()) {
                logTv.setText(Translator.get(Keys.SpecialContactsEmpty));
            } else {
                SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Translator.getCurrentLocale());
                StringBuilder sb = new StringBuilder();
                int limit = Math.min(events.size(), 30);
                for (int i = 0; i < limit; i++) {
                    SpecialContactsStore.ChangeEvent ev = events.get(i);
                    sb.append("\u2022 ").append(fmt.format(new Date(ev.timestampMs)))
                            .append(" \u00B7 ").append(ev.label).append(": ").append(formatEventSummary(ev.changeSummary));
                    if (i + 1 < limit) sb.append("\n");
                }
                logTv.setText(sb.toString());
            }
            body.addView(logTv, UiSheetComponents.matchWrap());

            if (!events.isEmpty()) {
                TextView clearBtn = UiSheetComponents.createActionButton(
                        activity, p, mediumTf, Translator.get(Keys.SpecialContactsClearLog),
                        UiSheetComponents.BUTTON_DANGER);
                clearBtn.setOnClickListener(v -> new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.SpecialContactsClearLog))
                        .setMessage(Translator.get(Keys.SpecialContactsClearLogConfirm))
                        .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                            SpecialContactsStore.clearEvents();
                            logTv.setText(Translator.get(Keys.SpecialContactsEmpty));
                            clearBtn.setVisibility(View.GONE);
                            sheet.showToast(Translator.get(Keys.Done));
                        })
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show());
                ui.bind(clearBtn, OPT_CLEAR_LOG);
                body.addView(clearBtn, UiSheetComponents.topMarginLp(activity, 12));
            }
            historyCard.addView(body, UiSheetComponents.matchWrap());
            content.addView(historyCard, UiSheetComponents.topMarginLp(activity, 12));

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static int getVisibleSpecialContactsCount() {
        SpecialContactsStore.State scState = SpecialContactsStore.load();
        int acc = UserConfig.getSelectedAccount();
        int count = 0;
        for (Long uid : scState.trackedUserIds) {
            if (uid != null && uid > 0L && !PrivacyContext.isConcealedDialog(acc, uid)) {
                count++;
            }
        }
        return count;
    }

    private static String formatPillCount(int visibleCount) {
        return visibleCount <= 0
                ? Translator.get(Keys.CopyAttrOff)
                : Translator.get(Keys.SpecialContactsTrackedCount, visibleCount);
    }

    private static String formatEventSummary(String rawSummary) {
        if (rawSummary == null || rawSummary.isEmpty()) return "";
        String[] parts = rawSummary.split(" \u00B7 ");
        StringBuilder out = new StringBuilder(rawSummary.length() + 16);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) out.append(" \u00B7 ");
            String part = parts[i];
            if (part.startsWith("Name: ")) {
                out.append(Translator.get(Keys.SpecialContactsLogName)).append(": ")
                        .append(part.substring(6).replace(" -> ", " \u2192 "));
            } else if (part.startsWith("Username: ")) {
                out.append(Translator.get(Keys.SpecialContactsLogUsername)).append(": ")
                        .append(part.substring(10).replace(" -> ", " \u2192 "));
            } else if (part.startsWith("Status: ")) {
                String st = part.substring(8).trim();
                out.append(Translator.get(Keys.SpecialContactsLogStatus)).append(": ")
                        .append(localizeStatusToken(st));
            } else {
                out.append(part.replace(" -> ", " \u2192 "));
            }
        }
        return out.toString();
    }

    private static String localizeStatusToken(String token) {
        if ("Online".equalsIgnoreCase(token)) return Translator.get(Keys.SpecialContactsStatusOnline);
        if ("Offline".equalsIgnoreCase(token)) return Translator.get(Keys.SpecialContactsStatusOffline);
        if ("Recently".equalsIgnoreCase(token)) return Translator.get(Keys.SpecialContactsStatusRecently);
        if ("LastWeek".equalsIgnoreCase(token)) return Translator.get(Keys.SpecialContactsStatusLastWeek);
        if ("LastMonth".equalsIgnoreCase(token)) return Translator.get(Keys.SpecialContactsStatusLastMonth);
        return token;
    }

    private static void pickSpecialContact(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            TextView valueRef,
            Runnable onChanged) {
        final Map<Long, String> picked = new LinkedHashMap<>();
        SpecialContactsStore.State scState = SpecialContactsStore.load();
        int acc = UserConfig.getSelectedAccount();
        for (Long uid : scState.trackedUserIds) {
            if (uid == null || uid <= 0L) continue;
            if (PrivacyContext.isConcealedDialog(acc, uid)) continue;
            SpecialContactsStore.Snapshot snap = scState.lastSnapshots.get(uid);
            String snapName = snap != null ? snap.name : null;
            picked.put(uid, UiChatPickerPage.resolveChatDisplayName(uid, snapName));
        }

        UiChatPickerPage.SelectionAdapter adapter = new UiChatPickerPage.SelectionAdapter() {
            @Override public Map<Long, String> getSelectedSnapshot() { return new LinkedHashMap<>(picked); }
            @Override public boolean isSelected(long dialogId) { return picked.containsKey(dialogId); }
            @Override public void setSelected(long dialogId, String title, boolean selected) {
                if (dialogId <= 0L) {
                    sheet.showToast(Translator.get(Keys.SpecialContactsUserOnlyToast));
                    return;
                }
                if (selected) {
                    String clean = UiChatPickerPage.resolveChatDisplayName(dialogId, title);
                    if (!SpecialContactsStore.isTracked(dialogId)) {
                        String username = LocalDialogCatalog.resolvePeerUsername(dialogId);
                        SpecialContactsStore.toggleTracked(dialogId, clean, username != null ? username : "");
                    }
                    picked.put(dialogId, clean);
                    SpecialContactsHooks.init();
                    sheet.showToast(Translator.get(Keys.SpecialContactsTrackedToast));
                } else {
                    if (SpecialContactsStore.isTracked(dialogId)) {
                        SpecialContactsStore.toggleTracked(dialogId, "", "");
                    }
                    picked.remove(dialogId);
                    sheet.showToast(Translator.get(Keys.SpecialContactsUntrackedToast));
                }
                if (valueRef != null) {
                    valueRef.setText(formatPillCount(getVisibleSpecialContactsCount()));
                }
                if (onChanged != null) onChanged.run();
            }
        };
        UiChatPickerPage.open(activity, sheet, p, mediumTf, rtl,
                Translator.get(Keys.SpecialContactsTrack), adapter, () -> {
                    if (valueRef != null) {
                        valueRef.setText(formatPillCount(getVisibleSpecialContactsCount()));
                    }
                    if (onChanged != null) onChanged.run();
                });
    }
}
