package com.magiii.televipnext.features.ai.ui;

import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.ai.core.AiModelEntry;
import com.magiii.televipnext.features.ai.core.AiProvider;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Multi-select {@code /models} catalog picker sub-page with a pinned search header and sticky
 * bottom {@code Apply} button.
 */
final class AiModelSyncPage {

    private static final int SYNC_MODELS_PAGE_LIMIT = 120;

    private AiModelSyncPage() {}

    static void open(
            AiSettingsSheet.SettingsHost host,
            AiProvider draft,
            List<AiModelEntry> discovered,
            Runnable onApplied) {
        AiSettingsSheet.SearchBar searchBar = new AiSettingsSheet.SearchBar(
                host.activity, host.p, host.rtl, Translator.get(Keys.AiSearchModelsHint));
        LinearLayout page = host.sheet.pushPage(
                Translator.get(Keys.AiSyncModelsTitle), searchBar::cancelDebounce);
        if (page == null) return;

        Map<String, AiModelEntry> discoveredById = new LinkedHashMap<>();
        for (AiModelEntry e : discovered) {
            discoveredById.put(e.id, e);
        }
        Set<String> selectedIds = new LinkedHashSet<>();
        for (AiModelEntry existing : draft.models) {
            if (existing != null && !existing.id.isEmpty()) {
                selectedIds.add(existing.id);
            }
        }

        // Float currently selected models to the top on initial open so active selections are visible immediately
        List<AiModelEntry> orderedCatalog = new ArrayList<>(discovered.size());
        for (AiModelEntry e : discovered) {
            if (selectedIds.contains(e.id)) orderedCatalog.add(e);
        }
        for (AiModelEntry e : discovered) {
            if (!selectedIds.contains(e.id)) orderedCatalog.add(e);
        }

        LinearLayout pinnedTop = new LinearLayout(host.activity);
        pinnedTop.setOrientation(LinearLayout.VERTICAL);
        pinnedTop.setPadding(host.dp(14), 0, host.dp(14), host.dp(8));
        pinnedTop.addView(searchBar.root, UiSheetComponents.matchWrap());

        final boolean[] selectedOnly = {false};
        LinearLayout filterRow = new LinearLayout(host.activity);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView allChip = UiSheetComponents.createCompactChip(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.CommonCountBadge, Translator.get(Keys.AiContextFilterAll), orderedCatalog.size()),
                true);
        TextView selChip = UiSheetComponents.createCompactChip(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiModelsSelectedFilter, selectedIds.size()),
                false);
        LinearLayout.LayoutParams sChipLp = UiSheetComponents.wrapWrap();
        sChipLp.setMarginStart(host.dp(6));
        filterRow.addView(allChip, UiSheetComponents.wrapWrap());
        filterRow.addView(selChip, sChipLp);
        pinnedTop.addView(filterRow, UiSheetComponents.topMarginLp(host.activity, 8));
        host.sheet.addTopPagePinnedHeader(pinnedTop, UiSheetComponents.matchWrap());

        TextView applyBtn = UiSheetComponents.createActionButton(
                host.activity, host.p, host.mediumTf,
                Translator.get(Keys.AiSyncModelsApply, selectedIds.size()),
                UiSheetComponents.BUTTON_PRIMARY);
        host.sheet.addTopPagePinnedFooter(applyBtn, UiSheetComponents.matchWrap());

        LinearLayout listCard = UiSheetComponents.createCard(host.activity, host.p);
        page.addView(listCard, UiSheetComponents.matchWrap());

        Runnable updateCounts = () -> {
            applyBtn.setText(Translator.get(Keys.AiSyncModelsApply, selectedIds.size()));
            selChip.setText(Translator.get(Keys.AiModelsSelectedFilter, selectedIds.size()));
        };

        Runnable[] renderListRef = new Runnable[1];
        Runnable syncFilterStyles = () -> {
            UiSheetComponents.styleSelectChip(host.activity, host.p, host.mediumTf, allChip, !selectedOnly[0]);
            UiSheetComponents.styleSelectChip(host.activity, host.p, host.mediumTf, selChip, selectedOnly[0]);
        };
        allChip.setOnClickListener(v -> {
            if (!selectedOnly[0]) return;
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            selectedOnly[0] = false;
            syncFilterStyles.run();
            renderListRef[0].run();
        });
        selChip.setOnClickListener(v -> {
            if (selectedOnly[0]) return;
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            selectedOnly[0] = true;
            syncFilterStyles.run();
            renderListRef[0].run();
        });

        Runnable renderList = () -> {
            String q = AiSettingsSheet.trimmedText(searchBar.input).toLowerCase(Locale.US);
            listCard.removeAllViews();
            int shown = 0;
            int totalMatched = 0;
            for (AiModelEntry entry : orderedCatalog) {
                boolean checked = selectedIds.contains(entry.id);
                if (selectedOnly[0] && !checked) continue;
                if (!q.isEmpty()
                        && !entry.id.toLowerCase(Locale.US).contains(q)
                        && !entry.displayName.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                totalMatched++;
                if (shown >= SYNC_MODELS_PAGE_LIMIT) continue;

                if (shown > 0) listCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
                LinearLayout row = new LinearLayout(host.activity);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setMinimumHeight(host.dp(48));
                row.setPadding(host.dp(16), host.dp(11), host.dp(16), host.dp(11));
                row.setBackground(UiDesign.createRowRipple(host.p.ripple));

                TextView t = new TextView(host.activity);
                t.setText((checked ? "\u2713  " : "") + entry.getEffectiveName());
                t.setTextColor(checked ? host.p.tokens.accentText : host.p.textPrimary);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                t.setTypeface(checked ? host.mediumTf : Typeface.DEFAULT);
                AiSettingsSheet.applyRtlGravity(t, host.rtl);
                row.addView(t, UiSheetComponents.matchWrap());

                if (!entry.displayName.isEmpty() && !entry.displayName.equals(entry.id)) {
                    TextView sub = new TextView(host.activity);
                    sub.setText(entry.id);
                    sub.setTextColor(host.p.textSecondary);
                    sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    AiSettingsSheet.applyRtlGravity(sub, host.rtl);
                    row.addView(sub, UiSheetComponents.topMarginLp(host.activity, 2));
                }
                if (entry.capabilities != null && !entry.capabilities.isEmpty()) {
                    UiWrapFlowLayout caps = new UiWrapFlowLayout(host.activity, 5f, 4f, host.rtl);
                    for (String cap : entry.capabilities) {
                        caps.addView(AiModelPickerPage.buildCapabilityBadge(host.activity, host.p, cap));
                    }
                    row.addView(caps, UiSheetComponents.topMarginLp(host.activity, 4));
                }

                row.setOnClickListener(v -> {
                    boolean nowSel = !selectedIds.remove(entry.id);
                    if (nowSel) selectedIds.add(entry.id);
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    updateCounts.run();
                    if (selectedOnly[0] && !nowSel) {
                        renderListRef[0].run();
                    } else {
                        t.setText((nowSel ? "\u2713  " : "") + entry.getEffectiveName());
                        t.setTextColor(nowSel ? host.p.tokens.accentText : host.p.textPrimary);
                        t.setTypeface(nowSel ? host.mediumTf : Typeface.DEFAULT);
                    }
                });
                listCard.addView(row, UiSheetComponents.matchWrap());
                shown++;
            }

            if (totalMatched == 0) {
                TextView empty = new TextView(host.activity);
                empty.setText(Translator.get(Keys.AiNoMatchingModels));
                empty.setTextColor(host.p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(host.dp(16), host.dp(16), host.dp(16), host.dp(16));
                listCard.addView(empty, UiSheetComponents.matchWrap());
            } else if (totalMatched > SYNC_MODELS_PAGE_LIMIT) {
                listCard.addView(UiSheetComponents.createDivider(host.activity, host.p));
                TextView more = new TextView(host.activity);
                more.setText("+" + (totalMatched - SYNC_MODELS_PAGE_LIMIT)
                        + " (" + Translator.get(Keys.AiSearchModelsHint) + ")");
                more.setTextColor(host.p.textMuted);
                more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                more.setGravity(Gravity.CENTER);
                more.setPadding(host.dp(16), host.dp(10), host.dp(16), host.dp(12));
                listCard.addView(more, UiSheetComponents.matchWrap());
            }
        };
        renderListRef[0] = renderList;
        searchBar.bindQueryChanged(renderList);
        renderList.run();

        applyBtn.setOnClickListener(v -> {
            searchBar.cancelDebounce();
            List<AiModelEntry> merged = new ArrayList<>();
            for (String id : selectedIds) {
                AiModelEntry existing = draft.findModel(id);
                if (existing != null) {
                    AiModelEntry copy = existing.copy();
                    AiModelEntry disc = discoveredById.get(id);
                    if (disc != null && disc.capabilities != null) {
                        for (String cap : disc.capabilities) {
                            copy.setCapability(cap, true);
                        }
                    }
                    merged.add(copy);
                } else {
                    AiModelEntry disc = discoveredById.get(id);
                    merged.add(disc != null ? disc.copy() : AiModelEntry.create(id));
                }
            }
            draft.models = merged;
            draft.normalize();
            host.sheet.popPage();
            if (onApplied != null) onApplied.run();
        });
    }
}
