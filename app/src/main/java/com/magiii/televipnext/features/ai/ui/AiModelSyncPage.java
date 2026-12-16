package com.magiii.televipnext.features.ai.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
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
    private static final long SEARCH_DEBOUNCE_MS = 120L;

    private AiModelSyncPage() {}

    static void open(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            Handler main,
            AiProvider draft,
            List<AiModelEntry> discovered,
            Runnable onApplied) {
        final Runnable[] pendingRenderHolder = new Runnable[1];
        LinearLayout page = sheet.pushPage(Translator.get(Keys.AiSyncModelsTitle), () -> {
            if (pendingRenderHolder[0] != null) main.removeCallbacks(pendingRenderHolder[0]);
        });
        if (page == null) return;

        final Map<String, AiModelEntry> discoveredById = new LinkedHashMap<>();
        for (AiModelEntry e : discovered) {
            discoveredById.put(e.id, e);
        }
        final Set<String> selectedIds = new LinkedHashSet<>();
        for (AiModelEntry existing : draft.models) {
            if (existing != null && !existing.id.isEmpty()) {
                selectedIds.add(existing.id);
            }
        }

        // Pinned search bar at top of sub-page
        LinearLayout searchContainer = new LinearLayout(activity);
        searchContainer.setOrientation(LinearLayout.HORIZONTAL);
        searchContainer.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        searchContainer.setGravity(Gravity.CENTER_VERTICAL);
        searchContainer.setMinimumHeight(AndroidHelpers.dp(activity, 42));
        searchContainer.setBackground(UiDesign.createInsetSurfaceDrawable(p, AndroidHelpers.dp(activity, 12)));

        ImageView searchIv = new ImageView(activity);
        searchIv.setImageDrawable(UiVectorIcons.searchIcon(p.textMuted));
        searchIv.setScaleType(ImageView.ScaleType.FIT_CENTER);

        EditText searchEt = new EditText(activity);
        searchEt.setHint(Translator.get(Keys.AiSearchModelsHint));
        searchEt.setHintTextColor(p.textMuted);
        searchEt.setTextColor(p.textPrimary);
        searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        searchEt.setSingleLine(true);
        searchEt.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        searchEt.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        searchEt.setBackground(null);
        searchEt.setPadding(AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 8),
                AndroidHelpers.dp(activity, 8), AndroidHelpers.dp(activity, 8));

        ImageView clearBtn = new ImageView(activity);
        clearBtn.setImageDrawable(UiVectorIcons.closeIcon(p.textSecondary));
        clearBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int clrPad = AndroidHelpers.dp(activity, 11);
        clearBtn.setPadding(clrPad, clrPad, clrPad, clrPad);
        clearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, AndroidHelpers.dp(activity, 20)));
        clearBtn.setVisibility(View.GONE);

        int iconPx = AndroidHelpers.dp(activity, 18);
        LinearLayout.LayoutParams sIvLp = new LinearLayout.LayoutParams(iconPx, iconPx);
        LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams clrLp = new LinearLayout.LayoutParams(
                AndroidHelpers.dp(activity, 38), AndroidHelpers.dp(activity, 38));
        if (rtl) {
            sIvLp.rightMargin = AndroidHelpers.dp(activity, 12);
            searchContainer.addView(clearBtn, clrLp);
            searchContainer.addView(searchEt, etLp);
            searchContainer.addView(searchIv, sIvLp);
        } else {
            sIvLp.leftMargin = AndroidHelpers.dp(activity, 12);
            searchContainer.addView(searchIv, sIvLp);
            searchContainer.addView(searchEt, etLp);
            searchContainer.addView(clearBtn, clrLp);
        }

        LinearLayout.LayoutParams shLp = UiSheetComponents.matchWrap();
        shLp.setMargins(AndroidHelpers.dp(activity, 14), 0, AndroidHelpers.dp(activity, 14), AndroidHelpers.dp(activity, 8));
        sheet.addTopPagePinnedHeader(searchContainer, shLp);

        // Sticky Apply button in pinned footer
        TextView applyBtn = UiSheetComponents.createActionButton(
                activity, p, mediumTf,
                Translator.get(Keys.AiSyncModelsApply, selectedIds.size()),
                UiSheetComponents.BUTTON_PRIMARY);
        sheet.addTopPagePinnedFooter(applyBtn, UiSheetComponents.matchWrap());

        LinearLayout listCard = UiSheetComponents.createCard(activity, p);
        page.addView(listCard, UiSheetComponents.matchWrap());

        Runnable updateApplyLabel = () -> applyBtn.setText(
                Translator.get(Keys.AiSyncModelsApply, selectedIds.size()));

        Runnable renderList = () -> {
            String q = searchEt.getText() != null
                    ? searchEt.getText().toString().trim().toLowerCase(Locale.US) : "";
            listCard.removeAllViews();
            int shown = 0;
            int totalMatched = 0;
            for (AiModelEntry entry : discovered) {
                if (!q.isEmpty()
                        && !entry.id.toLowerCase(Locale.US).contains(q)
                        && !entry.displayName.toLowerCase(Locale.US).contains(q)) {
                    continue;
                }
                totalMatched++;
                if (shown >= SYNC_MODELS_PAGE_LIMIT) continue;

                if (shown > 0) listCard.addView(UiSheetComponents.createDivider(activity, p));
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setMinimumHeight(AndroidHelpers.dp(activity, 48));
                row.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 11));
                row.setBackground(UiDesign.createRowRipple(p.ripple));

                boolean checked = selectedIds.contains(entry.id);
                TextView t = new TextView(activity);
                t.setText((checked ? "\u2713  " : "") + entry.getEffectiveName());
                t.setTextColor(checked ? p.tokens.accentText : p.textPrimary);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
                t.setTypeface(checked ? mediumTf : Typeface.DEFAULT);
                t.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                row.addView(t, UiSheetComponents.matchWrap());

                if (!entry.displayName.isEmpty() && !entry.displayName.equals(entry.id)) {
                    TextView sub = new TextView(activity);
                    sub.setText(entry.id);
                    sub.setTextColor(p.textSecondary);
                    sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                    sub.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
                    sub.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                    LinearLayout.LayoutParams subLp = UiSheetComponents.matchWrap();
                    subLp.topMargin = AndroidHelpers.dp(activity, 2);
                    row.addView(sub, subLp);
                }
                if (entry.capabilities != null && !entry.capabilities.isEmpty()) {
                    UiWrapFlowLayout caps = new UiWrapFlowLayout(activity, 5f, 4f, rtl);
                    for (String cap : entry.capabilities) {
                        caps.addView(AiModelPickerPage.buildCapabilityBadge(activity, p, cap));
                    }
                    LinearLayout.LayoutParams cLp = UiSheetComponents.matchWrap();
                    cLp.topMargin = AndroidHelpers.dp(activity, 4);
                    row.addView(caps, cLp);
                }

                row.setOnClickListener(v -> {
                    boolean nowSel;
                    if (selectedIds.contains(entry.id)) {
                        selectedIds.remove(entry.id);
                        nowSel = false;
                    } else {
                        selectedIds.add(entry.id);
                        nowSel = true;
                    }
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    t.setText((nowSel ? "\u2713  " : "") + entry.getEffectiveName());
                    t.setTextColor(nowSel ? p.tokens.accentText : p.textPrimary);
                    t.setTypeface(nowSel ? mediumTf : Typeface.DEFAULT);
                    updateApplyLabel.run();
                });
                listCard.addView(row, UiSheetComponents.matchWrap());
                shown++;
            }

            if (totalMatched == 0) {
                TextView empty = new TextView(activity);
                empty.setText(Translator.get(Keys.AiNoMatchingModels));
                empty.setTextColor(p.textSecondary);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 16));
                listCard.addView(empty, UiSheetComponents.matchWrap());
            } else if (totalMatched > SYNC_MODELS_PAGE_LIMIT) {
                listCard.addView(UiSheetComponents.createDivider(activity, p));
                TextView more = new TextView(activity);
                more.setText("+" + (totalMatched - SYNC_MODELS_PAGE_LIMIT) + " (" + Translator.get(Keys.AiSearchModelsHint) + ")");
                more.setTextColor(p.textMuted);
                more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
                more.setGravity(Gravity.CENTER);
                more.setPadding(AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 10),
                        AndroidHelpers.dp(activity, 16), AndroidHelpers.dp(activity, 12));
                listCard.addView(more, UiSheetComponents.matchWrap());
            }
        };
        pendingRenderHolder[0] = renderList;
        renderList.run();

        clearBtn.setOnClickListener(v -> {
            searchEt.setText("");
            main.removeCallbacks(renderList);
            renderList.run();
        });
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearBtn.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
                main.removeCallbacks(renderList);
                main.postDelayed(renderList, SEARCH_DEBOUNCE_MS);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                main.removeCallbacks(renderList);
            }
        });

        applyBtn.setOnClickListener(v -> {
            main.removeCallbacks(renderList);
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
            sheet.popPage();
            if (onApplied != null) onApplied.run();
        });
    }
}
