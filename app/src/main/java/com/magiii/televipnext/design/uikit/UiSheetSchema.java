package com.magiii.televipnext.design.uikit;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.core.utils.Utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * Pure-Java Single Source of Truth schema for declarative config bottom sheets.
 *
 * <p>Each option is declared once (ID, i18n keys, control kind, and state getter/setter).
 * {@link #toSpec()} derives the immutable {@link UiSheetSpec} for Settings Search and Deep Links,
 * and {@link #show(Context, UiDesign.Palette, Runnable)} renders the full {@link UiBottomSheet}
 * (master switch, cards, section headers, toggles, chips, value rows, hints, dimming, auto-enable
 * master, long-press link copy, and deep-link spotlight) from the exact same definition.
 */
public final class UiSheetSchema<S> {

    @FunctionalInterface
    public interface MultiChipStateGetter<S> {
        boolean isSelected(S state, int index);
    }

    @FunctionalInterface
    public interface MultiChipToggleHandler<S> {
        void onToggle(S state, int index, boolean nextSelected);
    }

    @FunctionalInterface
    public interface ValueClickHandler<S> {
        void onClick(
                Activity activity,
                UiDesign.Palette palette,
                S state,
                Runnable ensureMasterEnabled,
                Runnable persist);
    }

    private enum MasterMode {
        NONE,
        PINNED,
        INLINE_CARD
    }

    private interface ItemSpec<S> {
        UiOptionSpec optionSpec();

        void render(
                UiSheetScope ui,
                LinearLayout card,
                S state,
                Runnable ensureMasterEnabled,
                Runnable persist,
                Runnable onChanged,
                List<Runnable> refreshHooks);
    }

    private static final class CardSpec<S> {
        final String headerTitleKey;
        final int badgeColor;
        final int badgeIcon;
        final boolean dimWithMaster;
        final List<ItemSpec<S>> items;

        CardSpec(
                String headerTitleKey,
                int badgeColor,
                int badgeIcon,
                boolean dimWithMaster,
                List<ItemSpec<S>> items) {
            this.headerTitleKey = headerTitleKey;
            this.badgeColor = badgeColor;
            this.badgeIcon = badgeIcon;
            this.dimWithMaster = dimWithMaster;
            this.items = Collections.unmodifiableList(items);
        }
    }

    private final UiSheetSpec.Kind kind;
    private final String id;
    private final int tabIndex;
    private final String sectionKey;
    private final boolean stealth;
    private final String keywords;
    private final float maxHeightRatio;
    private final int maxHeightDp;
    private final boolean keyboardInsets;
    private final Supplier<S> stateLoader;
    private final Consumer<S> stateSaver;
    private final Consumer<S> afterSave;
    private final MasterMode masterMode;
    private final String masterHintKey;
    private final Predicate<S> masterGetter;
    private final BiConsumer<S, Boolean> masterSetter;
    private final List<CardSpec<S>> cards;
    private final UiSheetSpec cachedSpec;

    private UiSheetSchema(Builder<S> b) {
        this.kind = b.kind;
        this.id = b.id;
        this.tabIndex = b.tabIndex;
        this.sectionKey = b.sectionKey;
        this.stealth = b.stealth;
        this.keywords = b.keywords;
        this.maxHeightRatio = b.maxHeightRatio;
        this.maxHeightDp = b.maxHeightDp;
        this.keyboardInsets = b.keyboardInsets;
        this.stateLoader = b.stateLoader;
        this.stateSaver = b.stateSaver;
        this.afterSave = b.afterSave;
        this.masterMode = b.masterMode;
        this.masterHintKey = b.masterHintKey;
        this.masterGetter = b.masterGetter;
        this.masterSetter = b.masterSetter;
        this.cards = Collections.unmodifiableList(new ArrayList<>(b.cards));
        this.cachedSpec = buildSpec();
    }

    public static <S> Builder<S> row(String id, int tabIndex, String sectionKey) {
        return new Builder<>(id, UiSheetSpec.Kind.SHEET_ROW, tabIndex, sectionKey);
    }

    public static <S> Builder<S> cardSheet(String id, int tabIndex, String sectionKey) {
        return new Builder<>(id, UiSheetSpec.Kind.ENTRY_CARD, tabIndex, sectionKey);
    }

    /** Returns the immutable {@link UiSheetSpec} derived directly from this schema's declared items. */
    public UiSheetSpec toSpec() {
        return cachedSpec;
    }

    private UiSheetSpec buildSpec() {
        List<UiOptionSpec> opts = new ArrayList<>();
        for (CardSpec<S> card : cards) {
            for (ItemSpec<S> item : card.items) {
                UiOptionSpec opt = item.optionSpec();
                if (opt != null) {
                    opts.add(opt);
                }
            }
        }
        UiSheetSpec.Builder sb = kind == UiSheetSpec.Kind.ENTRY_CARD
                ? UiSheetSpec.card(id, tabIndex, sectionKey)
                : UiSheetSpec.row(id, tabIndex, sectionKey);
        if (stealth) sb.stealth();
        sb.keywords(keywords);
        sb.options(opts);
        return sb.build();
    }

    /** Renders and presents the sheet directly from this schema. */
    public void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(id), maxHeightRatio, maxHeightDp);
            if (keyboardInsets) {
                sheet.enableKeyboardInsets();
            }
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);
            LinearLayout content = sheet.content;

            final S state = stateLoader != null ? stateLoader.get() : null;
            final List<LinearLayout> gatedCards = new ArrayList<>();
            final List<Runnable> refreshHooks = new ArrayList<>();
            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];

            final Runnable applyMasterAlpha = () -> {
                if (masterGetter != null && !gatedCards.isEmpty()) {
                    ui.applyEnabledAlpha(masterGetter.test(state),
                            gatedCards.toArray(new LinearLayout[0]));
                }
            };

            final Runnable persist = () -> {
                if (stateSaver != null) {
                    stateSaver.accept(state);
                }
                if (afterSave != null) {
                    afterSave.accept(state);
                }
                for (Runnable hook : refreshHooks) {
                    hook.run();
                }
                applyMasterAlpha.run();
                if (onChanged != null) {
                    onChanged.run();
                }
            };

            final Runnable ensureMasterEnabled = () -> {
                if (masterGetter != null && masterSetter != null && !masterGetter.test(state)) {
                    masterSetter.accept(state, true);
                    if (masterSwRef[0] != null) {
                        masterSwRef[0].setChecked(true, true);
                    }
                }
            };

            boolean hasLeadingContent = false;
            if (masterMode == MasterMode.PINNED && masterGetter != null && masterSetter != null) {
                masterSwRef[0] = ui.master(
                        id, null,
                        () -> masterGetter.test(state),
                        v -> masterSetter.accept(state, v),
                        persist);
            } else if (masterMode == MasterMode.INLINE_CARD && masterGetter != null && masterSetter != null) {
                LinearLayout masterCard = ui.card();
                masterSwRef[0] = ui.masterInline(
                        masterCard, id, null,
                        () -> masterGetter.test(state),
                        v -> masterSetter.accept(state, v),
                        persist);
                if (masterHintKey != null) {
                    ui.hint(masterCard, masterHintKey);
                }
                content.addView(masterCard, UiSheetComponents.matchWrap());
                hasLeadingContent = true;
            }

            for (int i = 0; i < cards.size(); i++) {
                CardSpec<S> spec = cards.get(i);
                LinearLayout card = ui.card();
                if (spec.headerTitleKey != null) {
                    ui.sectionHeader(card, spec.headerTitleKey, spec.badgeColor, spec.badgeIcon);
                }
                for (ItemSpec<S> item : spec.items) {
                    item.render(ui, card, state, ensureMasterEnabled, persist, onChanged, refreshHooks);
                }
                content.addView(card, (i == 0 && !hasLeadingContent)
                        ? UiSheetComponents.matchWrap()
                        : UiSheetComponents.topMarginLp(activity, 12));
                if (spec.dimWithMaster) {
                    gatedCards.add(card);
                }
            }

            for (Runnable hook : refreshHooks) {
                hook.run();
            }
            applyMasterAlpha.run();
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    static int indexOfInt(int[] arr, int val, int fallback) {
        if (arr == null || arr.length == 0) return 0;
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == val) return i;
        }
        return Math.max(0, Math.min(fallback, arr.length - 1));
    }

    static boolean shouldAutoEnableMasterOnChip(boolean autoEnableOnZero, int selectedIndex) {
        return autoEnableOnZero || selectedIndex != 0;
    }

    public static final class Builder<S> {
        private final String id;
        private final UiSheetSpec.Kind kind;
        private final int tabIndex;
        private final String sectionKey;
        private boolean stealth;
        private String keywords = "";
        private float maxHeightRatio = 0.88f;
        private int maxHeightDp = 640;
        private boolean keyboardInsets;
        private Supplier<S> stateLoader;
        private Consumer<S> stateSaver;
        private Consumer<S> afterSave;
        private MasterMode masterMode = MasterMode.NONE;
        private String masterHintKey;
        private Predicate<S> masterGetter;
        private BiConsumer<S, Boolean> masterSetter;
        private final List<CardSpec<S>> cards = new ArrayList<>();

        private Builder(String id, UiSheetSpec.Kind kind, int tabIndex, String sectionKey) {
            this.id = id;
            this.kind = kind;
            this.tabIndex = tabIndex;
            this.sectionKey = sectionKey;
        }

        public Builder<S> stealth() {
            this.stealth = true;
            return this;
        }

        public Builder<S> keywords(String keywords) {
            this.keywords = keywords != null ? keywords : "";
            return this;
        }

        public Builder<S> sheetHeight(float maxHeightRatio, int maxHeightDp) {
            this.maxHeightRatio = maxHeightRatio;
            this.maxHeightDp = maxHeightDp;
            return this;
        }

        public Builder<S> keyboardInsets() {
            this.keyboardInsets = true;
            return this;
        }

        public Builder<S> state(Supplier<S> loader, Consumer<S> saver) {
            this.stateLoader = loader;
            this.stateSaver = saver;
            return this;
        }

        public Builder<S> afterSave(Consumer<S> afterSave) {
            this.afterSave = afterSave;
            return this;
        }

        public Builder<S> pinnedMaster(Predicate<S> isEnabled, BiConsumer<S, Boolean> setEnabled) {
            this.masterMode = MasterMode.PINNED;
            this.masterHintKey = null;
            this.masterGetter = isEnabled;
            this.masterSetter = setEnabled;
            return this;
        }

        public Builder<S> inlineMasterCard(
                String hintKey, Predicate<S> isEnabled, BiConsumer<S, Boolean> setEnabled) {
            this.masterMode = MasterMode.INLINE_CARD;
            this.masterHintKey = hintKey;
            this.masterGetter = isEnabled;
            this.masterSetter = setEnabled;
            return this;
        }

        public Builder<S> card(
                String headerTitleKey, int badgeColor, int badgeIcon, Consumer<CardBuilder<S>> config) {
            return card(headerTitleKey, badgeColor, badgeIcon, true, config);
        }

        public Builder<S> card(
                String headerTitleKey,
                int badgeColor,
                int badgeIcon,
                boolean dimWithMaster,
                Consumer<CardBuilder<S>> config) {
            CardBuilder<S> cb = new CardBuilder<>(headerTitleKey != null);
            config.accept(cb);
            cards.add(new CardSpec<>(headerTitleKey, badgeColor, badgeIcon, dimWithMaster, cb.items));
            return this;
        }

        public UiSheetSchema<S> build() {
            return new UiSheetSchema<>(this);
        }
    }

    public static final class CardBuilder<S> {
        private final boolean hasHeader;
        private final List<ItemSpec<S>> items = new ArrayList<>();

        private CardBuilder(boolean hasHeader) {
            this.hasHeader = hasHeader;
        }

        private boolean defaultDivider() {
            return hasHeader || !items.isEmpty();
        }

        public CardBuilder<S> toggle(
                String optionId,
                String titleKey,
                String descKey,
                Predicate<S> getter,
                BiConsumer<S, Boolean> setter) {
            return toggle(optionId, titleKey, descKey, getter, setter, true, defaultDivider());
        }

        public CardBuilder<S> toggle(
                String optionId,
                String titleKey,
                String descKey,
                Predicate<S> getter,
                BiConsumer<S, Boolean> setter,
                boolean autoEnableMaster,
                boolean withDivider) {
            final UiOptionSpec opt = descKey != null
                    ? UiOptionSpec.of(optionId, titleKey, descKey)
                    : UiOptionSpec.of(optionId, titleKey);
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return opt;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    UiDesign.PillSwitchView sw = ui.toggle(
                            card, opt,
                            () -> getter.test(state),
                            v -> {
                                if (autoEnableMaster && v) ensureMasterEnabled.run();
                                setter.accept(state, v);
                            },
                            persist,
                            withDivider);
                    if (sw != null) {
                        refreshHooks.add(() -> sw.setChecked(getter.test(state), true));
                    }
                }
            });
            return this;
        }

        /** Independent toggle that manages its own persistence without touching the sheet's master state. */
        public CardBuilder<S> independentToggle(
                String optionId,
                String titleKey,
                String descKey,
                UiSheetComponents.BoolGetter getter,
                UiSheetComponents.BoolSetter setter) {
            final UiOptionSpec opt = descKey != null
                    ? UiOptionSpec.of(optionId, titleKey, descKey)
                    : UiOptionSpec.of(optionId, titleKey);
            final boolean withDivider = defaultDivider();
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return opt;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    ui.toggle(card, opt, getter, setter, onChanged, withDivider);
                }
            });
            return this;
        }

        public CardBuilder<S> chips(
                String optionId,
                String titleKey,
                String descKey,
                Supplier<String[]> labelsSupplier,
                ToIntFunction<S> selectedIndexGetter,
                ObjIntConsumer<S> onSelectedIndex,
                boolean withDivider) {
            return chips(optionId, titleKey, descKey, null, labelsSupplier,
                    selectedIndexGetter, onSelectedIndex, null, withDivider);
        }

        public CardBuilder<S> chips(
                String optionId,
                String titleKey,
                String descKey,
                Supplier<String> subtitleSupplier,
                Supplier<String[]> labelsSupplier,
                ToIntFunction<S> selectedIndexGetter,
                ObjIntConsumer<S> onSelectedIndex,
                java.util.function.IntPredicate isChipEnabled,
                boolean withDivider) {
            return chips(optionId, titleKey, descKey, subtitleSupplier, labelsSupplier,
                    selectedIndexGetter, onSelectedIndex, isChipEnabled, withDivider, true);
        }

        public CardBuilder<S> chips(
                String optionId,
                String titleKey,
                String descKey,
                Supplier<String> subtitleSupplier,
                Supplier<String[]> labelsSupplier,
                ToIntFunction<S> selectedIndexGetter,
                ObjIntConsumer<S> onSelectedIndex,
                java.util.function.IntPredicate isChipEnabled,
                boolean withDivider,
                boolean autoEnableOnZero) {
            final UiOptionSpec opt = descKey != null
                    ? UiOptionSpec.of(optionId, titleKey, descKey)
                    : UiOptionSpec.of(optionId, titleKey);
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return opt;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    String subtitle = subtitleSupplier != null ? subtitleSupplier.get() : null;
                    Runnable sync = ui.chips(
                            card, opt, subtitle,
                            labelsSupplier.get(),
                            () -> selectedIndexGetter.applyAsInt(state),
                            idx -> {
                                onSelectedIndex.accept(state, idx);
                                if (shouldAutoEnableMasterOnChip(autoEnableOnZero, idx)) {
                                    ensureMasterEnabled.run();
                                }
                                persist.run();
                            },
                            isChipEnabled,
                            withDivider);
                    refreshHooks.add(sync);
                }
            });
            return this;
        }

        public CardBuilder<S> chipGrid(
                String optionId,
                String titleKey,
                String descKey,
                Supplier<String[]> labelsSupplier,
                int[] rowCounts,
                ToIntFunction<S> selectedIndexGetter,
                ObjIntConsumer<S> onSelectedIndex,
                boolean withDivider) {
            final UiOptionSpec opt = descKey != null
                    ? UiOptionSpec.of(optionId, titleKey, descKey)
                    : UiOptionSpec.of(optionId, titleKey);
            final int[] countsCopy = rowCounts != null ? rowCounts.clone() : null;
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return opt;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    UiSheetComponents.ChipGridRow row = ui.chipGrid(
                            card, opt,
                            labelsSupplier.get(),
                            countsCopy,
                            () -> selectedIndexGetter.applyAsInt(state),
                            idx -> {
                                onSelectedIndex.accept(state, idx);
                                ensureMasterEnabled.run();
                                persist.run();
                            },
                            withDivider);
                    refreshHooks.add(row::syncSelection);
                }
            });
            return this;
        }

        /**
         * Adds a multi-select toggleable chip grid (e.g. {@code {3, 2}} for 5 category filters)
         * backed by {@link UiSheetComponents#createSelectChip}.
         */
        public CardBuilder<S> multiChipGrid(
                String optionId,
                String titleKey,
                String descKey,
                Supplier<String[]> labelsSupplier,
                int[] rowCounts,
                MultiChipStateGetter<S> isSelectedGetter,
                MultiChipToggleHandler<S> onToggle,
                boolean withDivider) {
            final UiOptionSpec opt = descKey != null
                    ? UiOptionSpec.of(optionId, titleKey, descKey)
                    : UiOptionSpec.of(optionId, titleKey);
            final int[] countsCopy = rowCounts != null ? rowCounts.clone() : null;
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return opt;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    if (withDivider) {
                        card.addView(UiSheetComponents.createDivider(ui.activity, ui.palette));
                    }
                    LinearLayout box = new LinearLayout(ui.activity);
                    box.setOrientation(LinearLayout.VERTICAL);
                    box.setPadding(
                            UiSheetComponents.dp(ui.activity, 16),
                            UiSheetComponents.dp(ui.activity, 12),
                            UiSheetComponents.dp(ui.activity, 16),
                            UiSheetComponents.dp(ui.activity, 14));

                    String title = Translator.get(opt.titleKey);
                    if (title != null && !title.isEmpty()) {
                        TextView titleTv = new TextView(ui.activity);
                        titleTv.setText(title);
                        titleTv.setTextColor(ui.palette.textPrimary);
                        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                        titleTv.setTypeface(ui.mediumTf);
                        titleTv.setGravity(ui.rtl ? Gravity.RIGHT : Gravity.LEFT);
                        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
                        box.addView(titleTv, UiSheetComponents.matchWrap());
                    }

                    String[] labels = labelsSupplier.get();
                    final TextView[] chips = new TextView[labels.length];
                    final Runnable sync = () -> {
                        for (int i = 0; i < chips.length; i++) {
                            UiSheetComponents.styleSelectChip(
                                    ui.activity, ui.palette, ui.mediumTf, chips[i],
                                    isSelectedGetter.isSelected(state, i));
                        }
                    };

                    int[] effectiveRows = (countsCopy != null && countsCopy.length > 0)
                            ? countsCopy
                            : new int[]{labels.length};

                    LinearLayout grid = new LinearLayout(ui.activity);
                    grid.setOrientation(LinearLayout.VERTICAL);
                    LinearLayout.LayoutParams gridLp = UiSheetComponents.matchWrap();
                    if (title != null && !title.isEmpty()) {
                        gridLp.topMargin = UiSheetComponents.dp(ui.activity, 9);
                    }

                    int offset = 0;
                    for (int r = 0; r < effectiveRows.length && offset < labels.length; r++) {
                        int count = Math.min(Math.max(1, effectiveRows[r]), labels.length - offset);
                        LinearLayout chipRow = new LinearLayout(ui.activity);
                        chipRow.setOrientation(LinearLayout.HORIZONTAL);
                        chipRow.setLayoutDirection(ui.rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
                        LinearLayout.LayoutParams rLp = UiSheetComponents.matchWrap();
                        if (r > 0) rLp.topMargin = UiSheetComponents.dp(ui.activity, 8);

                        for (int col = 0; col < count; col++) {
                            final int idx = offset + col;
                            TextView chip = UiSheetComponents.createSelectChip(
                                    ui.activity, ui.palette, ui.mediumTf,
                                    labels[idx], isSelectedGetter.isSelected(state, idx));
                            chip.setOnClickListener(v -> {
                                boolean next = !isSelectedGetter.isSelected(state, idx);
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                if (next) ensureMasterEnabled.run();
                                onToggle.onToggle(state, idx, next);
                                persist.run();
                            });
                            chips[idx] = chip;
                            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                            if (col > 0) cLp.setMarginStart(UiSheetComponents.dp(ui.activity, 4));
                            if (col + 1 < count) cLp.setMarginEnd(UiSheetComponents.dp(ui.activity, 4));
                            chipRow.addView(chip, cLp);
                        }
                        offset += count;
                        grid.addView(chipRow, rLp);
                    }

                    box.addView(grid, gridLp);
                    card.addView(box, UiSheetComponents.matchWrap());
                    ui.bind(box, opt);
                    refreshHooks.add(sync);
                }
            });
            return this;
        }

        public CardBuilder<S> intPresets(
                String optionId,
                String titleKey,
                String descKey,
                int[] presets,
                int defaultIndex,
                IntFunction<String> labelFormatter,
                ToIntFunction<S> valueGetter,
                ObjIntConsumer<S> valueSetter) {
            return intPresets(
                    optionId, titleKey, descKey, presets, defaultIndex,
                    labelFormatter, valueGetter, valueSetter, defaultDivider());
        }

        public CardBuilder<S> intPresets(
                String optionId,
                String titleKey,
                String descKey,
                int[] presets,
                int defaultIndex,
                IntFunction<String> labelFormatter,
                ToIntFunction<S> valueGetter,
                ObjIntConsumer<S> valueSetter,
                boolean withDivider) {
            final int[] copy = presets.clone();
            return chips(
                    optionId, titleKey, descKey,
                    () -> {
                        String[] labels = new String[copy.length];
                        for (int i = 0; i < copy.length; i++) {
                            labels[i] = labelFormatter.apply(copy[i]);
                        }
                        return labels;
                    },
                    s -> indexOfInt(copy, valueGetter.applyAsInt(s), defaultIndex),
                    (s, idx) -> {
                        if (idx >= 0 && idx < copy.length) {
                            valueSetter.accept(s, copy[idx]);
                        }
                    },
                    withDivider);
        }

        /**
         * Adds a unified {@link UiValuePickerRow} combining 1-tap presets, {@code - [value] +}
         * fine stepper, inline numeric typing, and an optional smooth slider.
         */
        public CardBuilder<S> intValue(
                String optionId,
                String titleKey,
                String descKey,
                int min,
                int max,
                int step,
                int[] presets,
                boolean showSlider,
                IntFunction<String> labelFormatter,
                ToIntFunction<S> valueGetter,
                ObjIntConsumer<S> valueSetter) {
            return intValue(
                    optionId, titleKey, descKey, min, max, step, presets, showSlider,
                    labelFormatter, valueGetter, valueSetter, defaultDivider());
        }

        public CardBuilder<S> intValue(
                String optionId,
                String titleKey,
                String descKey,
                int min,
                int max,
                int step,
                int[] presets,
                boolean showSlider,
                IntFunction<String> labelFormatter,
                ToIntFunction<S> valueGetter,
                ObjIntConsumer<S> valueSetter,
                boolean withDivider) {
            return intValue(
                    optionId, titleKey, descKey, min, max, step, presets, showSlider,
                    false, labelFormatter, null, null, valueGetter, valueSetter, withDivider);
        }

        public CardBuilder<S> intValue(
                String optionId,
                String titleKey,
                String descKey,
                int min,
                int max,
                int step,
                int[] presets,
                boolean showSlider,
                boolean decimalKeyboard,
                IntFunction<String> labelFormatter,
                IntFunction<String> editTextFormatter,
                UiValuePickerRow.DirectInputParser directParser,
                ToIntFunction<S> valueGetter,
                ObjIntConsumer<S> valueSetter) {
            return intValue(
                    optionId, titleKey, descKey, min, max, step, presets, showSlider,
                    decimalKeyboard, labelFormatter, editTextFormatter, directParser,
                    valueGetter, valueSetter, defaultDivider());
        }

        public CardBuilder<S> intValue(
                String optionId,
                String titleKey,
                String descKey,
                int min,
                int max,
                int step,
                int[] presets,
                boolean showSlider,
                boolean decimalKeyboard,
                IntFunction<String> labelFormatter,
                IntFunction<String> editTextFormatter,
                UiValuePickerRow.DirectInputParser directParser,
                ToIntFunction<S> valueGetter,
                ObjIntConsumer<S> valueSetter,
                boolean withDivider) {
            final UiOptionSpec opt = UiOptionSpec.of(optionId, titleKey, descKey);
            final int[] presetsCopy = presets != null ? presets.clone() : null;
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return opt;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    ui.sheet.enableKeyboardInsets();
                    String title = Translator.get(opt.titleKey);
                    String desc = opt.descKey != null ? Translator.get(opt.descKey) : null;
                    UiValuePickerRow.Spec.Builder specBuilder = UiValuePickerRow.Spec
                            .builder(title, min, max, valueGetter.applyAsInt(state))
                            .desc(desc)
                            .step(step)
                            .presets(presetsCopy)
                            .slider(showSlider)
                            .stepper(true)
                            .directEdit(true)
                            .decimalKeyboard(decimalKeyboard)
                            .formatter(labelFormatter)
                            .onChanged((val, fromUser, finished) -> {
                                if (!fromUser) return;
                                valueSetter.accept(state, val);
                                if (finished) {
                                    ensureMasterEnabled.run();
                                    persist.run();
                                }
                            });
                    if (editTextFormatter != null) {
                        specBuilder.editTextFormatter(editTextFormatter);
                    }
                    if (directParser != null) {
                        specBuilder.directParser(directParser);
                    }
                    UiValuePickerRow.Handle handle = ui.valuePicker(card, opt, specBuilder.build(), withDivider);
                    refreshHooks.add(() -> handle.setValue(valueGetter.applyAsInt(state)));
                }
            });
            return this;
        }

        public CardBuilder<S> value(
                String optionId,
                String titleKey,
                String subtitleKey,
                Function<S, String> valueFormatter,
                ValueClickHandler<S> onClick) {
            final UiOptionSpec opt = UiOptionSpec.of(optionId, titleKey);
            final boolean withDivider = defaultDivider();
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return opt;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    String desc = subtitleKey != null ? Translator.get(subtitleKey) : null;
                    final TextView valTv = ui.valueText(
                            card, opt.id, Translator.get(opt.titleKey), desc,
                            valueFormatter.apply(state),
                            () -> onClick.onClick(ui.activity, ui.palette, state, ensureMasterEnabled, persist),
                            withDivider);
                    refreshHooks.add(() -> valTv.setText(valueFormatter.apply(state)));
                }
            });
            return this;
        }

        public CardBuilder<S> hint(String textKey) {
            return dynamicHint(() -> Translator.get(textKey));
        }

        public CardBuilder<S> dynamicHint(Supplier<String> textSupplier) {
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return null;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    UiSheetComponents.addCardHint(ui.activity, ui.palette, ui.rtl, card, textSupplier.get());
                }
            });
            return this;
        }

        public CardBuilder<S> customView(BiConsumer<UiSheetScope, LinearLayout> renderer) {
            items.add(new ItemSpec<S>() {
                @Override
                public UiOptionSpec optionSpec() {
                    return null;
                }

                @Override
                public void render(
                        UiSheetScope ui,
                        LinearLayout card,
                        S state,
                        Runnable ensureMasterEnabled,
                        Runnable persist,
                        Runnable onChanged,
                        List<Runnable> refreshHooks) {
                    if (renderer != null) {
                        renderer.accept(ui, card);
                    }
                }
            });
            return this;
        }
    }
}
