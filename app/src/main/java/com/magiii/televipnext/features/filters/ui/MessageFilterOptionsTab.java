package com.magiii.televipnext.features.filters.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.features.filters.FilterListImporter;
import com.magiii.televipnext.features.filters.MessageFilterConfig;
import com.magiii.televipnext.features.filters.MessageFilterConfig.ImportResult;
import com.magiii.televipnext.features.filters.MessageFilterConfig.State;
import com.magiii.televipnext.features.filters.MessageFilterHooks;
import com.magiii.televipnext.features.filters.MessageSnapshotExtractor;
import com.magiii.televipnext.features.filters.TurritFilterImporter;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiFilePicker;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Builds and renders Tab 2 (display mode, behavior switches, whitelisted chats,
 * and import/export/clear actions) inside {@link MessageFiltersSheet}.
 */
final class MessageFilterOptionsTab {

    static final class Refs {
        final LinearLayout displayCard;
        final LinearLayout behaviorCard;
        final LinearLayout whitelistChatsCard;
        final LinearLayout ioCard;
        final LinearLayout whitelistChatsList;
        final int[] displayModeVals;
        final TextView[] dmChips;
        final UiDesign.PillSwitchView swMaskList;
        final UiDesign.PillSwitchView swBlockMedia;
        final UiDesign.PillSwitchView swNotif;
        final UiDesign.PillSwitchView swOwn;
        final UiDesign.PillSwitchView swQuoteMask;
        final UiDesign.PillSwitchView swBlockReact;
        final UiDesign.PillSwitchView swPublicSearch;
        final TextView impFileBtn;
        final TextView impTurritBtn;
        final AtomicBoolean fileImportBusy = new AtomicBoolean(false);
        final AtomicBoolean turritImportBusy = new AtomicBoolean(false);

        Refs(
                LinearLayout displayCard,
                LinearLayout behaviorCard,
                LinearLayout whitelistChatsCard,
                LinearLayout ioCard,
                LinearLayout whitelistChatsList,
                int[] displayModeVals,
                TextView[] dmChips,
                UiDesign.PillSwitchView swMaskList,
                UiDesign.PillSwitchView swBlockMedia,
                UiDesign.PillSwitchView swNotif,
                UiDesign.PillSwitchView swOwn,
                UiDesign.PillSwitchView swQuoteMask,
                UiDesign.PillSwitchView swBlockReact,
                UiDesign.PillSwitchView swPublicSearch,
                TextView impFileBtn,
                TextView impTurritBtn) {
            this.displayCard = displayCard;
            this.behaviorCard = behaviorCard;
            this.whitelistChatsCard = whitelistChatsCard;
            this.ioCard = ioCard;
            this.whitelistChatsList = whitelistChatsList;
            this.displayModeVals = displayModeVals;
            this.dmChips = dmChips;
            this.swMaskList = swMaskList;
            this.swBlockMedia = swBlockMedia;
            this.swNotif = swNotif;
            this.swOwn = swOwn;
            this.swQuoteMask = swQuoteMask;
            this.swBlockReact = swBlockReact;
            this.swPublicSearch = swPublicSearch;
            this.impFileBtn = impFileBtn;
            this.impTurritBtn = impTurritBtn;
        }
    }

    private MessageFilterOptionsTab() {}

    static Refs build(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            int errorColor,
            LinearLayout optionsTab,
            AtomicBoolean dismissed,
            Runnable notifyChanged) {
        LinearLayout displayCard = UiSheetComponents.createCard(activity, p);
        displayCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.FilterDisplayMode),
                Color.rgb(175, 82, 222), UiVectorIcons.ICON_UI));
        displayCard.addView(UiSheetComponents.createDivider(activity, p));

        final int[] displayModeVals = {
                MessageFilterConfig.MODE_HIDE,
                MessageFilterConfig.MODE_COMPACT,
                MessageFilterConfig.MODE_BLUR
        };
        final String[] displayModeLabels = {
                Translator.get(Keys.FilterDisplayHide),
                Translator.get(Keys.FilterDisplayCompact),
                Translator.get(Keys.FilterDisplayBlur)
        };
        LinearLayout dmWrap = new LinearLayout(activity);
        dmWrap.setOrientation(LinearLayout.HORIZONTAL);
        dmWrap.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        dmWrap.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12));
        final TextView[] dmChips = new TextView[displayModeVals.length];
        for (int i = 0; i < displayModeVals.length; i++) {
            final int mode = displayModeVals[i];
            TextView ch = MessageFilterSheetWidgets.makeChip(activity, p, mediumTf, displayModeLabels[i]);
            ch.setGravity(Gravity.CENTER);
            ch.setOnClickListener(v -> {
                if (MessageFilterConfig.getState().displayMode == mode) return;
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (MessageFilterConfig.updateStateIfChanged(s -> {
                    if (s.displayMode == mode) return false;
                    s.displayMode = mode;
                    return true;
                })) {
                    notifyChanged.run();
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) dlp.setMarginStart(UiSheetComponents.dp(activity, 8));
            dmWrap.addView(ch, dlp);
            dmChips[i] = ch;
        }
        displayCard.addView(dmWrap, UiSheetComponents.matchWrap());
        optionsTab.addView(displayCard, UiSheetComponents.matchWrap());

        LinearLayout behaviorCard = UiSheetComponents.createCard(activity, p);
        UiDesign.PillSwitchView swMaskList = MessageFilterSheetWidgets.addStateToggleRow(
                activity, p, rtl, behaviorCard,
                Translator.get(Keys.FilterOptMaskChatList), null,
                s -> s.maskChatListPreview, (s, val) -> s.maskChatListPreview = val,
                notifyChanged, false);
        UiDesign.PillSwitchView swBlockMedia = MessageFilterSheetWidgets.addStateToggleRow(
                activity, p, rtl, behaviorCard,
                Translator.get(Keys.FilterOptBlockMedia), null,
                s -> s.blockMediaAutoDownload, (s, val) -> s.blockMediaAutoDownload = val,
                notifyChanged, true);
        UiDesign.PillSwitchView swNotif = MessageFilterSheetWidgets.addStateToggleRow(
                activity, p, rtl, behaviorCard,
                Translator.get(Keys.FilterOptSuppressNotif), null,
                s -> s.suppressNotifications, (s, val) -> s.suppressNotifications = val,
                notifyChanged, true);
        UiDesign.PillSwitchView swOwn = MessageFilterSheetWidgets.addStateToggleRow(
                activity, p, rtl, behaviorCard,
                Translator.get(Keys.FilterOptNeverOwn), null,
                s -> s.neverFilterOwnMessages, (s, val) -> s.neverFilterOwnMessages = val,
                notifyChanged, true);
        UiDesign.PillSwitchView swQuoteMask = MessageFilterSheetWidgets.addStateToggleRow(
                activity, p, rtl, behaviorCard,
                Translator.get(Keys.FilterOptQuoteMask),
                Translator.get(Keys.FilterOptQuoteMaskDesc),
                s -> s.quoteMaskEnabled, (s, val) -> s.quoteMaskEnabled = val,
                notifyChanged, true);
        UiDesign.PillSwitchView swBlockReact = MessageFilterSheetWidgets.addStateToggleRow(
                activity, p, rtl, behaviorCard,
                Translator.get(Keys.FilterOptBlockReactions),
                Translator.get(Keys.FilterOptBlockReactionsDesc),
                s -> s.blockShadowBannedReactions, (s, val) -> s.blockShadowBannedReactions = val,
                notifyChanged, true);
        UiDesign.PillSwitchView swPublicSearch = MessageFilterSheetWidgets.addStateToggleRow(
                activity, p, rtl, behaviorCard,
                Translator.get(Keys.FilterOptPublicSearch),
                Translator.get(Keys.FilterOptPublicSearchDesc),
                s -> s.filterPublicSearchChannels, (s, val) -> s.filterPublicSearchChannels = val,
                notifyChanged, true);
        optionsTab.addView(behaviorCard, UiSheetComponents.topMarginLp(activity, 12));

        LinearLayout whitelistChatsCard = UiSheetComponents.createCard(activity, p);
        whitelistChatsCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.FilterWhitelistedChats),
                Color.rgb(16, 185, 129), UiVectorIcons.ICON_MESSAGES));
        LinearLayout whitelistChatsList = new LinearLayout(activity);
        whitelistChatsList.setOrientation(LinearLayout.VERTICAL);
        whitelistChatsCard.addView(whitelistChatsList, UiSheetComponents.matchWrap());
        optionsTab.addView(whitelistChatsCard, UiSheetComponents.topMarginLp(activity, 12));

        LinearLayout ioCard = UiSheetComponents.createCard(activity, p);
        ioCard.addView(UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, Translator.get(Keys.FilterImportExport),
                Color.rgb(14, 165, 233), UiVectorIcons.ICON_CONNECTIONS));
        ioCard.addView(UiSheetComponents.createDivider(activity, p));

        LinearLayout ioBody = new LinearLayout(activity);
        ioBody.setOrientation(LinearLayout.VERTICAL);
        ioBody.setPadding(
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12),
                UiSheetComponents.dp(activity, 14),
                UiSheetComponents.dp(activity, 12));

        LinearLayout ioBtnRow = new LinearLayout(activity);
        ioBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        ioBtnRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        TextView impClipBtn = MessageFilterSheetWidgets.makeActionPill(
                activity, p, mediumTf, Translator.get(Keys.FilterImportClipboard), true);
        TextView expJsonBtn = MessageFilterSheetWidgets.makeActionPill(
                activity, p, mediumTf, Translator.get(Keys.FilterExportJson), false);

        impClipBtn.setOnClickListener(v -> {
            String clip = AndroidHelpers.readClipboardText(activity);
            if (TextUtils.isEmpty(clip)) {
                sheet.showToast(Translator.get(Keys.FilterImportNone));
                return;
            }
            ImportResult res = TurritFilterImporter.isTurritJson(clip)
                    ? TurritFilterImporter.importIntoConfigFromJson(clip, MessageSnapshotExtractor::resolveLocalPeerTitle)
                    : MessageFilterConfig.importFromJson(clip);
            if (res.totalAdded() > 0 && !MessageFilterConfig.isEnabled()) {
                MessageFilterConfig.setEnabled(true);
                MessageFilterHooks.init();
            }
            notifyChanged.run();
            String msg = res.totalAdded() > 0
                    ? Translator.get(Keys.FilterImportResult, res.totalAdded())
                    : Translator.get(Keys.FilterImportNone);
            sheet.showToast(msg);
        });

        expJsonBtn.setOnClickListener(v -> {
            AndroidHelpers.copyToClipboard(activity, "TeleVip Next Filters JSON",
                    MessageFilterConfig.exportJson(MessageFilterConfig.getState()));
            sheet.showToast(Translator.get(Keys.FilterCopiedToClipboard));
        });

        LinearLayout.LayoutParams ioBtnLp1 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams ioBtnLp2 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ioBtnLp2.setMarginStart(UiSheetComponents.dp(activity, 8));
        ioBtnRow.addView(impClipBtn, ioBtnLp1);
        ioBtnRow.addView(expJsonBtn, ioBtnLp2);
        ioBody.addView(ioBtnRow, UiSheetComponents.matchWrap());

        LinearLayout ioBtnRow2 = new LinearLayout(activity);
        ioBtnRow2.setOrientation(LinearLayout.HORIZONTAL);
        ioBtnRow2.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        TextView impFileBtn = MessageFilterSheetWidgets.makeActionPill(
                activity, p, mediumTf, Translator.get(Keys.FilterImportFile), false);
        TextView impUrlBtn = MessageFilterSheetWidgets.makeActionPill(
                activity, p, mediumTf, Translator.get(Keys.FilterSyncUrl), false);

        final TextView[] impFileBtnHolder = {impFileBtn};
        final AtomicBoolean[] busyHolder = new AtomicBoolean[1];

        File filesDir = activity.getFilesDir();
        TextView impTurritBtn = TurritFilterImporter.hasLocalTurritFiles(filesDir)
                ? MessageFilterSheetWidgets.makeActionPill(
                        activity, p, mediumTf, Translator.get(Keys.FilterImportTurrit), false)
                : null;

        Refs refs = new Refs(
                displayCard, behaviorCard, whitelistChatsCard, ioCard,
                whitelistChatsList, displayModeVals, dmChips,
                swMaskList, swBlockMedia, swNotif, swOwn, swQuoteMask, swBlockReact, swPublicSearch,
                impFileBtn, impTurritBtn);
        busyHolder[0] = refs.fileImportBusy;

        impFileBtn.setOnClickListener(v -> {
            if (busyHolder[0].get()) return;
            UiFilePicker.openDocument(activity, "*/*", null, uri -> {
                if (uri == null || !busyHolder[0].compareAndSet(false, true)) return;
                impFileBtnHolder[0].setEnabled(false);
                impFileBtnHolder[0].setAlpha(0.55f);
                FilterListImporter.runBackground(() -> {
                    ImportResult res = null;
                    try (InputStream is = activity.getContentResolver().openInputStream(uri)) {
                        if (is != null) {
                            byte[] buf = new byte[8192];
                            ByteArrayOutputStream baos = new ByteArrayOutputStream();
                            int n;
                            while ((n = is.read(buf)) > 0 && baos.size() < TurritFilterImporter.MAX_LOCAL_FILE_BYTES) {
                                baos.write(buf, 0, Math.min(n, TurritFilterImporter.MAX_LOCAL_FILE_BYTES - baos.size()));
                            }
                            String text = new String(baos.toByteArray(), StandardCharsets.UTF_8);
                            res = FilterListImporter.importFromTextOrJson(text, "File");
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                    final ImportResult finalRes = res;
                    MainThread.post(() -> {
                        busyHolder[0].set(false);
                        if (dismissed.get() || activity.isFinishing()) return;
                        impFileBtnHolder[0].setEnabled(MessageFilterConfig.isEnabled());
                        impFileBtnHolder[0].setAlpha(1f);
                        if (finalRes != null && finalRes.totalAdded() > 0) {
                            if (!MessageFilterConfig.isEnabled()) {
                                MessageFilterConfig.setEnabled(true);
                                MessageFilterHooks.init();
                            }
                            notifyChanged.run();
                            String msg = Translator.get(Keys.FilterImportResult, finalRes.totalAdded());
                            sheet.showToast(msg);
                        } else {
                            sheet.showToast(Translator.get(Keys.FilterImportNone));
                        }
                    });
                });
            });
        });

        impUrlBtn.setOnClickListener(v -> {
            EditText urlEt = UiDialog.createEditText(activity, "https://example.com/anti-ad.txt",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            new UiDialog.Builder(activity)
                    .setTitle(Translator.get(Keys.FilterSyncUrl))
                    .setView(urlEt)
                    .setPositiveButton(Translator.get(Keys.Done), () -> {
                        String url = urlEt.getText().toString().trim();
                        FilterListImporter.fetchAndImportUrl(url, res -> {
                            if (dismissed.get() || activity.isFinishing()) return;
                            if (res.totalAdded() > 0 && !MessageFilterConfig.isEnabled()) {
                                MessageFilterConfig.setEnabled(true);
                                MessageFilterHooks.init();
                            }
                            notifyChanged.run();
                            String msg = res.totalAdded() > 0
                                    ? Translator.get(Keys.FilterImportResult, res.totalAdded())
                                    : Translator.get(Keys.FilterImportNone);
                            sheet.showToast(msg);
                        }, err -> {
                            if (dismissed.get() || activity.isFinishing()) return;
                            sheet.showToast(err);
                        });
                    })
                    .setNegativeButton(Translator.get(Keys.Cancel), null)
                    .show();
        });

        LinearLayout.LayoutParams io2Lp1 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams io2Lp2 = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        io2Lp2.setMarginStart(UiSheetComponents.dp(activity, 8));
        ioBtnRow2.addView(impFileBtn, io2Lp1);
        ioBtnRow2.addView(impUrlBtn, io2Lp2);
        ioBody.addView(ioBtnRow2, UiSheetComponents.topMarginLp(activity, 8));

        if (impTurritBtn != null) {
            impTurritBtn.setOnClickListener(v -> {
                if (!refs.turritImportBusy.compareAndSet(false, true)) return;
                impTurritBtn.setEnabled(false);
                impTurritBtn.setAlpha(0.55f);
                FilterListImporter.runBackground(() -> {
                    ImportResult res = null;
                    try {
                        res = TurritFilterImporter.importIntoConfigFromLocalFiles(
                                filesDir, MessageSnapshotExtractor::resolveLocalPeerTitle);
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                    final ImportResult finalRes = res;
                    MainThread.post(() -> {
                        refs.turritImportBusy.set(false);
                        if (dismissed.get() || activity.isFinishing()) return;
                        impTurritBtn.setEnabled(MessageFilterConfig.isEnabled());
                        impTurritBtn.setAlpha(1f);
                        if (finalRes != null && finalRes.totalAdded() > 0) {
                            if (!MessageFilterConfig.isEnabled()) {
                                MessageFilterConfig.setEnabled(true);
                                MessageFilterHooks.init();
                            }
                            notifyChanged.run();
                            sheet.showToast(Translator.get(Keys.FilterImportResult, finalRes.totalAdded()));
                        } else {
                            sheet.showToast(Translator.get(Keys.FilterImportNone));
                        }
                    });
                });
            });
            ioBody.addView(impTurritBtn, UiSheetComponents.topMarginLp(activity, 8));
        }

        ioCard.addView(ioBody, UiSheetComponents.matchWrap());

        ioCard.addView(UiSheetComponents.createDivider(activity, p));
        LinearLayout clearAllRow = new LinearLayout(activity);
        clearAllRow.setOrientation(LinearLayout.HORIZONTAL);
        clearAllRow.setGravity(Gravity.CENTER);
        clearAllRow.setMinimumHeight(UiSheetComponents.dp(activity, 48));
        clearAllRow.setBackground(UiDesign.createRowRipple(p.ripple));
        TextView clearAllTv = new TextView(activity);
        clearAllTv.setText(Translator.get(Keys.FilterClearAll));
        clearAllTv.setTextColor(errorColor);
        clearAllTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        clearAllTv.setTypeface(mediumTf);
        clearAllRow.addView(clearAllTv);
        clearAllRow.setOnClickListener(v -> new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.FilterClearAll))
                .setMessage(Translator.get(Keys.FilterClearAllConfirm))
                .setPositiveButton(Translator.get(Keys.ClearAction), () -> {
                    MessageFilterConfig.clearAllRulesAndBans();
                    notifyChanged.run();
                    sheet.showToast(Translator.get(Keys.FilterClearAllDone));
                })
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show());
        ioCard.addView(clearAllRow, UiSheetComponents.matchWrap());
        optionsTab.addView(ioCard, UiSheetComponents.topMarginLp(activity, 12));

        return refs;
    }

    static void renderState(
            Activity activity,
            UiDesign.Palette p,
            boolean rtl,
            Refs refs,
            State st,
            Runnable notifyChanged) {
        for (int i = 0; i < refs.displayModeVals.length; i++) {
            MessageFilterSheetWidgets.styleChip(
                    activity, p, refs.dmChips[i], st.displayMode == refs.displayModeVals[i]);
        }

        refs.swMaskList.setChecked(st.maskChatListPreview, false);
        refs.swBlockMedia.setChecked(st.blockMediaAutoDownload, false);
        refs.swNotif.setChecked(st.suppressNotifications, false);
        refs.swOwn.setChecked(st.neverFilterOwnMessages, false);
        refs.swQuoteMask.setChecked(st.quoteMaskEnabled, false);
        refs.swBlockReact.setChecked(st.blockShadowBannedReactions, false);
        refs.swPublicSearch.setChecked(st.filterPublicSearchChannels, false);

        refs.whitelistChatsList.removeAllViews();
        if (st.whitelistedChats.isEmpty()) {
            refs.whitelistChatsCard.setVisibility(View.GONE);
        } else {
            refs.whitelistChatsCard.setVisibility(View.VISIBLE);
            for (MessageFilterConfig.ChatRef chat : st.whitelistedChats) {
                if (chat == null || chat.id == 0L) continue;
                final long did = chat.id;
                String title = chat.title;
                if (TextUtils.isEmpty(title)) {
                    title = MessageSnapshotExtractor.resolveLocalPeerTitle(did);
                }
                if (TextUtils.isEmpty(title)) {
                    title = "Chat " + did;
                }
                final String finalTitle = title;
                refs.whitelistChatsList.addView(UiSheetComponents.createDivider(activity, p));
                refs.whitelistChatsList.addView(MessageFilterSheetWidgets.buildRemovableItemRow(
                        activity, p, rtl, finalTitle, "ID " + did,
                        () -> new UiDialog.Builder(activity)
                                .setTitle(Translator.get(Keys.FilterWhitelistedChats))
                                .setMessage(finalTitle + " (ID " + did + ")")
                                .setPositiveButton(Translator.get(Keys.AiDeleteAction), () -> {
                                    MessageFilterConfig.setChatWhitelisted(did, null, false);
                                    notifyChanged.run();
                                })
                                .setNegativeButton(Translator.get(Keys.Cancel), null)
                                .show()));
            }
        }

        boolean masterOn = st.enabled;
        MessageFilterSheetWidgets.applyMasterEnabledState(refs.displayCard, masterOn);
        MessageFilterSheetWidgets.applyMasterEnabledState(refs.behaviorCard, masterOn);
        MessageFilterSheetWidgets.applyMasterEnabledState(refs.whitelistChatsCard, masterOn);
        MessageFilterSheetWidgets.applyMasterEnabledState(refs.ioCard, masterOn);
        if (refs.fileImportBusy.get()) {
            refs.impFileBtn.setEnabled(false);
        }
        if (refs.impTurritBtn != null && refs.turritImportBusy.get()) {
            refs.impTurritBtn.setEnabled(false);
        }
    }
}
