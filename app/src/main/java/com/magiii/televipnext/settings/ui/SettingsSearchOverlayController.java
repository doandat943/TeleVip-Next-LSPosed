package com.magiii.televipnext.settings.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.ui.theming.LiquidGlass;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Manages Pull-to-Search gestures, the fullscreen cross-tab search overlay, IME-aware
 * search result scrolling, layout-safe jump/highlight navigation, and virtual search actions
 * (e.g. Credits / Language / Updates / Bug Report) extracted from {@link SettingsActivity}.
 */
final class SettingsSearchOverlayController {

    interface Host {
        Context getContext();
        Handler getUiHandler();
        boolean isRtl();
        UiDesign.Palette getCurrentPalette();
        View getRootView();
        LinearLayout getNormalHeader();
        SettingsTabPagerView getTabPager();
        ScrollView getTabScrollView(int tab);
        LinearLayout getTabContainer(int tab);
        int getTabCount();
        ImageView createCircleIconButton(UiDesign.Palette p, Drawable icon);
        ImageView createBorderlessIconButton(UiDesign.Palette p, Drawable icon);
        LinearLayout createSurfaceCard(UiDesign.Palette p);
        View createHairlineDivider(UiDesign.Palette p);
        String buildSubtitleText(ConfigItem item);
    }

    private static final float PULL_MAX_DP = 96f;
    private static final float PULL_TRIGGER_DP = 62f;
    private static final int TAG_HIGHLIGHT_ANIMATOR = 0x5456_5401;
    private static final int TAG_HIGHLIGHT_ORIG_FG = 0x5456_5402;
    private static final Object NO_FOREGROUND_MARKER = new Object();

    private final Host host;
    private final List<SettingsSearchIndex.Entry> searchEntries = new ArrayList<>();
    private final Map<String, View> searchableRowViews = new HashMap<>();
    private final Map<String, Runnable> searchableActions = new HashMap<>();
    private final Map<String, Runnable> expandableOpenRunners = new HashMap<>();

    private boolean isSearchActive = false;
    private int searchAnimGeneration = 0;
    private SearchOverlayLayout searchOverlay;
    private LinearLayout searchHeader;
    private EditText searchInput;
    private ImageView searchClearBtn;
    private ScrollView searchResultsScroll;
    private LinearLayout searchResultsContainer;
    private LinearLayout pullHintPill;
    private ImageView pullHintIcon;
    private TextView pullHintText;
    private Boolean lastPullHintReady = null;
    private int lastSearchHeaderPadTop = 0;
    private int lastSearchPadBottom = 0;

    private int indexingTab = 0;
    private String indexingSectionTitle = "";
    private String indexingTabTitle = "";

    SettingsSearchOverlayController(Host host) {
        this.host = host;
    }

    boolean isSearchActive() {
        return isSearchActive;
    }

    void resetForRebuild(int initialHeaderPadTop, int initialBottomPad) {
        hideSearchKeyboard();
        isSearchActive = false;
        searchAnimGeneration++;
        searchOverlay = null;
        searchHeader = null;
        searchInput = null;
        searchClearBtn = null;
        searchResultsScroll = null;
        searchResultsContainer = null;
        pullHintPill = null;
        pullHintIcon = null;
        pullHintText = null;
        lastPullHintReady = null;
        lastSearchHeaderPadTop = initialHeaderPadTop;
        lastSearchPadBottom = initialBottomPad;
        searchEntries.clear();
        searchableRowViews.clear();
        searchableActions.clear();
        expandableOpenRunners.clear();
    }

    void onHostDestroy() {
        cancelSearchAnimations();
        resetForRebuild(0, 0);
    }

    void setIndexingContext(int tabIndex, String tabTitle, String sectionTitle) {
        this.indexingTab = tabIndex;
        this.indexingTabTitle = tabTitle != null ? tabTitle : "";
        this.indexingSectionTitle = sectionTitle != null ? sectionTitle : "";
    }

    void setIndexingSectionTitle(String sectionTitle) {
        this.indexingSectionTitle = sectionTitle != null ? sectionTitle : "";
    }

    void registerSearchEntry(
            String key,
            View targetRow,
            String title,
            String subtitle,
            String parentKey,
            String extraTerms) {
        if (key == null || key.isEmpty() || targetRow == null) return;
        searchableRowViews.put(key, targetRow);
        searchEntries.add(new SettingsSearchIndex.Entry(
                key, indexingTab, title, subtitle,
                indexingSectionTitle, indexingTabTitle,
                key, parentKey, extraTerms));
    }

    void registerActionEntry(
            String key,
            int tabIndex,
            String title,
            String subtitle,
            String sectionTitle,
            String tabTitle,
            String extraTerms,
            Runnable action) {
        if (key == null || key.isEmpty() || action == null) return;
        searchableActions.put(key, action);
        searchEntries.add(new SettingsSearchIndex.Entry(
                key, tabIndex, title, subtitle,
                sectionTitle, tabTitle,
                key, null, extraTerms));
    }

    void registerExpandableOpenRunner(String key, Runnable openRunner) {
        if (key != null && openRunner != null) {
            expandableOpenRunners.put(key, openRunner);
        }
    }

    String collectChildrenSearchTerms(List<ConfigItem> children) {
        if (children == null || children.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (ConfigItem c : children) {
            if (c == null || c.getKey() == null) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Translator.get(c.getKey()));
            String cSub = host.buildSubtitleText(c);
            if (cSub != null && !cSub.isEmpty()) {
                sb.append(' ').append(cSub);
            }
        }
        return sb.toString();
    }

    ScrollView createPullToSearchScrollView(View pullTarget, UiDesign.Palette p) {
        return new PullToSearchScrollView(host.getContext(), pullTarget, p);
    }

    LinearLayout createPullHintPill(UiDesign.Palette p) {
        Context ctx = host.getContext();
        boolean isRtl = host.isRtl();
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), dp(8), dp(16), dp(8));
        pill.setBackground(UiDesign.createPillDrawable(p, dp(20)));
        pill.setElevation(dp(4));

        pullHintIcon = new ImageView(ctx);
        pullHintIcon.setImageDrawable(UiVectorIcons.searchIcon(p.textSecondary));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(16), dp(16));

        pullHintText = new TextView(ctx);
        pullHintText.setText(Translator.get(Keys.PullToSearch));
        pullHintText.setTextColor(p.textSecondary);
        pullHintText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        pullHintText.setTypeface(AndroidHelpers.mediumTypeface());
        pullHintText.setSingleLine(true);

        if (isRtl) {
            iconLp.leftMargin = dp(7);
            pill.addView(pullHintText);
            pill.addView(pullHintIcon, iconLp);
        } else {
            iconLp.rightMargin = dp(7);
            pill.addView(pullHintIcon, iconLp);
            pill.addView(pullHintText);
        }
        pill.setVisibility(View.GONE);
        pill.setAlpha(0f);
        pullHintPill = pill;
        return pill;
    }

    void updatePullHintTopMargin(int targetTopMargin) {
        final LinearLayout pill = pullHintPill;
        if (pill == null || !(pill.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) pill.getLayoutParams();
        if (lp.topMargin == targetTopMargin) return;
        Runnable apply = () -> {
            if (pill != pullHintPill || !(pill.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
            FrameLayout.LayoutParams cur = (FrameLayout.LayoutParams) pill.getLayoutParams();
            if (cur.topMargin != targetTopMargin) {
                cur.topMargin = targetTopMargin;
                pill.setLayoutParams(cur);
            }
        };
        if (pill.isInLayout() || (host.getRootView() != null && host.getRootView().isInLayout())) {
            pill.post(apply);
        } else {
            apply.run();
        }
    }

    FrameLayout createSearchOverlay(UiDesign.Palette p, int statusH) {
        Context ctx = host.getContext();
        searchOverlay = new SearchOverlayLayout(ctx);
        searchOverlay.setVisibility(View.GONE);
        searchResultsScroll = buildSearchResultsView();
        searchOverlay.addView(searchResultsScroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        searchHeader = buildSearchHeader(p, statusH);
        searchOverlay.addView(searchHeader, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        searchHeader.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int h = b - t;
            int targetTop = h + dp(12);
            if (h > 0 && lastSearchHeaderPadTop != targetTop) {
                lastSearchHeaderPadTop = targetTop;
                applySearchResultsPaddingDeferred(targetTop, lastSearchPadBottom);
            }
        });
        return searchOverlay;
    }

    void updateTopInset(int statusTop) {
        final LinearLayout header = searchHeader;
        if (header == null) return;
        final int targetTopPad = Math.max(0, statusTop) + dp(8);
        final int targetBottomPad = dp(10);
        if (header.getPaddingTop() == targetTopPad && header.getPaddingBottom() == targetBottomPad) {
            return;
        }
        Runnable apply = () -> {
            if (header != searchHeader) return;
            if (header.getPaddingTop() != targetTopPad || header.getPaddingBottom() != targetBottomPad) {
                header.setPadding(0, targetTopPad, 0, targetBottomPad);
            }
        };
        if (header.isInLayout() || (host.getRootView() != null && host.getRootView().isInLayout())) {
            header.post(apply);
        } else {
            apply.run();
        }
    }

    void updateBottomInset(int navBottom, int imeBottom) {
        int desiredBottom = Math.max(navBottom, imeBottom) + dp(28);
        if (lastSearchPadBottom != desiredBottom) {
            lastSearchPadBottom = desiredBottom;
            applySearchResultsPaddingDeferred(lastSearchHeaderPadTop, desiredBottom);
        }
    }

    private void applySearchResultsPaddingDeferred(int topPad, int bottomPad) {
        final ScrollView sv = searchResultsScroll;
        if (sv == null) return;
        if (sv.getPaddingTop() == topPad && sv.getPaddingBottom() == bottomPad) return;
        Runnable apply = () -> {
            if (sv != searchResultsScroll) return;
            if (sv.getPaddingTop() != topPad || sv.getPaddingBottom() != bottomPad) {
                sv.setPadding(0, topPad, 0, bottomPad);
            }
        };
        if (sv.isInLayout() || (searchHeader != null && searchHeader.isInLayout())) {
            sv.post(apply);
        } else {
            apply.run();
        }
    }

    private void updatePullHint(float damped, float trigger, UiDesign.Palette p, boolean ready) {
        if (pullHintPill == null || pullHintIcon == null || pullHintText == null) return;
        float progress = Math.max(0f, Math.min(1f, damped / Math.max(1f, trigger)));
        if (progress < 0.08f) {
            if (pullHintPill.getVisibility() != View.GONE) {
                pullHintPill.setVisibility(View.GONE);
            }
            return;
        }
        if (pullHintPill.getVisibility() != View.VISIBLE) {
            pullHintPill.setVisibility(View.VISIBLE);
        }
        pullHintPill.setAlpha(Math.min(1f, progress * 1.15f));
        float scale = 0.86f + 0.14f * progress;
        pullHintPill.setScaleX(scale);
        pullHintPill.setScaleY(scale);

        int tint = ready ? p.tokens.accentText : p.textSecondary;
        if (lastPullHintReady == null || lastPullHintReady != ready) {
            lastPullHintReady = ready;
            pullHintIcon.setImageDrawable(UiVectorIcons.searchIcon(tint));
            pullHintText.setTextColor(tint);
            pullHintText.setText(Translator.get(ready ? Keys.ReleaseToSearch : Keys.PullToSearch));
        }
    }

    private void hidePullHint() {
        lastPullHintReady = null;
        if (pullHintPill == null) return;
        pullHintPill.animate().cancel();
        pullHintPill.setVisibility(View.GONE);
        pullHintPill.setAlpha(0f);
    }

    private LinearLayout buildSearchHeader(UiDesign.Palette p, int statusH) {
        Context ctx = host.getContext();
        boolean isRtl = host.isRtl();

        LinearLayout headerBox = new LinearLayout(ctx);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.setBackground(UiDesign.createTopScrimDrawable(p));
        headerBox.setPadding(0, statusH + dp(8), 0, dp(10));

        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), 0, dp(14), 0);

        ImageView backBtn = p.usesFloatingChrome
                ? host.createCircleIconButton(p, UiVectorIcons.backArrow(p.textPrimary))
                : host.createBorderlessIconButton(p, UiVectorIcons.backArrow(p.textPrimary));
        backBtn.setContentDescription(Translator.get(Keys.CommonBack));
        backBtn.setOnClickListener(v -> closeSearch());

        LinearLayout fieldPill = new LinearLayout(ctx);
        fieldPill.setOrientation(LinearLayout.HORIZONTAL);
        fieldPill.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        fieldPill.setGravity(Gravity.CENTER_VERTICAL);
        fieldPill.setMinimumHeight(dp(44));
        fieldPill.setPadding(dp(12), dp(2), dp(6), dp(2));
        fieldPill.setBackground(UiDesign.createPillDrawable(p, dp(22)));

        ImageView iconIv = new ImageView(ctx);
        iconIv.setImageDrawable(UiVectorIcons.searchIcon(p.textMuted));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(18), dp(18));

        searchInput = new EditText(ctx);
        searchInput.setBackground(null);
        searchInput.setHint(Translator.get(Keys.SearchSettingsHint));
        searchInput.setTextColor(p.textPrimary);
        searchInput.setHintTextColor(p.textMuted);
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        searchInput.setGravity(Gravity.CENTER_VERTICAL | (isRtl ? Gravity.RIGHT : Gravity.LEFT));
        searchInput.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        searchInput.setPadding(dp(4), dp(8), dp(4), dp(8));

        searchClearBtn = new ImageView(ctx);
        searchClearBtn.setImageDrawable(UiVectorIcons.closeIcon(p.textSecondary));
        searchClearBtn.setContentDescription(Translator.get(Keys.Cancel));
        searchClearBtn.setScaleType(ImageView.ScaleType.CENTER);
        searchClearBtn.setPadding(dp(10), dp(10), dp(10), dp(10));
        searchClearBtn.setBackground(UiDesign.createPillRippleOverlay(p.ripple, dp(20)));
        searchClearBtn.setVisibility(View.GONE);
        searchClearBtn.setOnClickListener(v -> {
            if (searchInput != null) {
                searchInput.setText("");
            }
        });

        LinearLayout.LayoutParams inputLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        if (isRtl) {
            iconLp.leftMargin = dp(8);
            clearLp.rightMargin = dp(2);
            fieldPill.addView(searchClearBtn, clearLp);
            fieldPill.addView(searchInput, inputLp);
            fieldPill.addView(iconIv, iconLp);
        } else {
            iconLp.rightMargin = dp(8);
            clearLp.leftMargin = dp(2);
            fieldPill.addView(iconIv, iconLp);
            fieldPill.addView(searchInput, inputLp);
            fieldPill.addView(searchClearBtn, clearLp);
        }

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                String q = s != null ? s.toString() : "";
                if (searchClearBtn != null) {
                    searchClearBtn.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                }
                renderSearchResults(q);
            }
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideSearchKeyboard();
                return true;
            }
            return false;
        });

        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        if (isRtl) {
            pillLp.rightMargin = dp(8);
            bar.addView(fieldPill, pillLp);
            bar.addView(backBtn, backLp);
        } else {
            pillLp.leftMargin = dp(8);
            bar.addView(backBtn, backLp);
            bar.addView(fieldPill, pillLp);
        }

        headerBox.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return headerBox;
    }

    private ScrollView buildSearchResultsView() {
        Context ctx = host.getContext();
        ScrollView sv = new ScrollView(ctx);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setClipToPadding(false);
        sv.setPadding(0, lastSearchHeaderPadTop, 0, lastSearchPadBottom);

        searchResultsContainer = new LinearLayout(ctx);
        searchResultsContainer.setOrientation(LinearLayout.VERTICAL);
        sv.addView(searchResultsContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    private void cancelSearchAnimations() {
        if (searchOverlay != null) searchOverlay.animate().withEndAction(null).cancel();
        if (searchHeader != null) searchHeader.animate().withEndAction(null).cancel();
        if (searchResultsScroll != null) searchResultsScroll.animate().withEndAction(null).cancel();
        LinearLayout normalHeader = host.getNormalHeader();
        SettingsTabPagerView tabPager = host.getTabPager();
        if (normalHeader != null) normalHeader.animate().withEndAction(null).cancel();
        if (tabPager != null) tabPager.animate().withEndAction(null).cancel();
    }

    private void resetSearchOverlayHidden() {
        if (searchInput != null) {
            searchInput.clearFocus();
            searchInput.setText("");
        }
        if (searchOverlay != null) {
            searchOverlay.setVisibility(View.GONE);
            searchOverlay.setAlpha(1f);
            searchOverlay.setTranslationY(0f);
            searchOverlay.setScaleX(1f);
            searchOverlay.setScaleY(1f);
        }
        if (searchHeader != null) {
            searchHeader.setAlpha(1f);
            searchHeader.setTranslationY(0f);
        }
        if (searchResultsScroll != null) {
            searchResultsScroll.setAlpha(1f);
        }
    }

    private void resetUnderlyingHidden() {
        LinearLayout normalHeader = host.getNormalHeader();
        SettingsTabPagerView tabPager = host.getTabPager();
        if (normalHeader != null) {
            normalHeader.setVisibility(View.GONE);
            normalHeader.setAlpha(1f);
        }
        if (tabPager != null) {
            tabPager.setVisibility(View.GONE);
            tabPager.setAlpha(1f);
            tabPager.setTranslationY(0f);
        }
    }

    private static float computeDampedPull(float rawPull, float maxPullPx) {
        if (rawPull <= 0f || maxPullPx <= 0f) return 0f;
        return maxPullPx * (1f - (float) Math.exp(-rawPull / (maxPullPx * 1.35f)));
    }

    void openSearch() {
        LinearLayout normalHeader = host.getNormalHeader();
        SettingsTabPagerView tabPager = host.getTabPager();
        if (isSearchActive || searchOverlay == null || searchHeader == null || searchResultsScroll == null
                || normalHeader == null || tabPager == null) {
            return;
        }
        isSearchActive = true;
        searchAnimGeneration++;
        for (int i = 0; i < host.getTabCount(); i++) {
            ScrollView sv = host.getTabScrollView(i);
            if (sv instanceof PullToSearchScrollView) {
                ((PullToSearchScrollView) sv).resetPullState();
            }
        }
        searchOverlay.resetPullState();
        cancelSearchAnimations();
        hidePullHint();
        resetUnderlyingHidden();

        searchOverlay.setVisibility(View.VISIBLE);
        searchOverlay.setAlpha(1f);
        searchOverlay.setTranslationY(0f);
        searchOverlay.setScaleX(1f);
        searchOverlay.setScaleY(1f);

        searchHeader.setAlpha(0f);
        searchHeader.setTranslationY(-dp(12));
        searchHeader.animate().alpha(1f).translationY(0f).setDuration(160).start();

        searchResultsScroll.setAlpha(0f);
        searchResultsScroll.scrollTo(0, 0);
        searchResultsScroll.animate().alpha(1f).setDuration(160).start();

        if (searchInput != null) {
            searchInput.setText("");
            searchInput.requestFocus();
            host.getUiHandler().postDelayed(() -> {
                if (!isSearchActive || searchInput == null) return;
                try {
                    searchInput.requestFocus();
                    InputMethodManager imm = (InputMethodManager) host.getContext()
                            .getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
                    }
                } catch (Throwable ignored) {}
            }, 60);
        }
        renderSearchResults("");
    }

    void closeSearch() {
        if (!isSearchActive) return;
        isSearchActive = false;
        searchAnimGeneration++;
        if (searchOverlay != null) {
            searchOverlay.resetPullState();
        }
        hideSearchKeyboard();
        cancelSearchAnimations();
        resetSearchOverlayHidden();
        LinearLayout normalHeader = host.getNormalHeader();
        SettingsTabPagerView tabPager = host.getTabPager();
        if (normalHeader != null) {
            normalHeader.setVisibility(View.VISIBLE);
            normalHeader.setAlpha(1f);
        }
        if (tabPager != null) {
            tabPager.setVisibility(View.VISIBLE);
            tabPager.setAlpha(1f);
            tabPager.setTranslationY(0f);
        }
    }

    void hideSearchKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) host.getContext()
                    .getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                View tokenView = searchInput != null ? searchInput : host.getRootView();
                if (tokenView != null) {
                    imm.hideSoftInputFromWindow(tokenView.getWindowToken(), 0);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void renderSearchResults(String query) {
        UiDesign.Palette p = host.getCurrentPalette();
        if (searchResultsContainer == null || p == null) return;
        searchResultsContainer.removeAllViews();

        int hMargin = dp(p.usesFloatingChrome ? 12 : 14);
        String trimmed = query != null ? query.trim() : "";
        if (trimmed.isEmpty()) {
            searchResultsContainer.addView(buildSearchEmptyState(
                    p, Translator.get(Keys.SearchSettingsHint), true));
            return;
        }

        List<SettingsSearchIndex.Entry> hits = SettingsSearchIndex.search(searchEntries, trimmed);
        if (hits.isEmpty()) {
            searchResultsContainer.addView(buildSearchEmptyState(
                    p, Translator.get(Keys.SearchNoResults), false));
            return;
        }

        LinearLayout card = host.createSurfaceCard(p);
        for (int i = 0; i < hits.size(); i++) {
            final SettingsSearchIndex.Entry entry = hits.get(i);
            if (i > 0) {
                card.addView(host.createHairlineDivider(p));
            }
            card.addView(buildSearchResultRow(entry, p));
        }
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardLp.setMargins(hMargin, 0, hMargin, dp(16));
        searchResultsContainer.addView(card, cardLp);
    }

    private LinearLayout buildSearchEmptyState(UiDesign.Palette p, String message, boolean showQuickChips) {
        Context ctx = host.getContext();
        boolean isRtl = host.isRtl();
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), showQuickChips ? dp(36) : dp(52), dp(24), dp(24));

        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(UiVectorIcons.searchIcon(p.textMuted));
        iv.setAlpha(0.65f);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        iconLp.bottomMargin = dp(10);
        box.addView(iv, iconLp);

        TextView tv = new TextView(ctx);
        tv.setText(message);
        tv.setTextColor(p.textMuted);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tv.setGravity(Gravity.CENTER);
        box.addView(tv);

        if (showQuickChips) {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            TextView capTv = new TextView(ctx);
            capTv.setText(Translator.get(Keys.SearchPopularLabel));
            capTv.setTextColor(p.textMuted);
            capTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            capTv.setTypeface(mediumTf);
            capTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            capTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            capLp.topMargin = dp(22);
            capLp.bottomMargin = dp(10);
            box.addView(capTv, capLp);

            UiWrapFlowLayout chipGroup = new UiWrapFlowLayout(ctx, 8f, 8f, isRtl);
            String[] popularKeys = {
                    Keys.GhostModeSettings,
                    Keys.ShowDeletedMessages,
                    Keys.AiPlatform,
                    Keys.TranslatorProvider,
                    Keys.HiddenChatsVault,
                    Keys.PrivacyShield,
                    Keys.LiquidGlassSettings,
                    Keys.SettingsBackupTitle
            };
            float chipRadius = dp(14);
            for (String key : popularKeys) {
                if (Keys.HiddenChatsVault.equals(key) && HiddenChatsConfig.isStealthHiddenInSettings()) {
                    continue;
                }
                if (Keys.LiquidGlassSettings.equals(key) && !LiquidGlass.isSupported()) {
                    continue;
                }
                final String label = Translator.get(key);
                if (label.isEmpty()) continue;
                TextView chip = new TextView(ctx);
                chip.setText(label);
                chip.setTextColor(p.tokens.accentText);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
                chip.setTypeface(mediumTf);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setPadding(dp(12), dp(7), dp(12), dp(7));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(p.accentSoft);
                bg.setCornerRadius(chipRadius);
                chip.setBackground(bg);
                chip.setForeground(UiDesign.createPillRippleOverlay(p.ripple, chipRadius));
                UiDesign.attachPressScale(chip);
                chip.setOnClickListener(v -> {
                    if (searchInput != null) {
                        searchInput.setText(label);
                        searchInput.setSelection(label.length());
                    }
                });
                chipGroup.addView(chip);
            }
            box.addView(chipGroup, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        return box;
    }

    private View buildSearchResultRow(SettingsSearchIndex.Entry entry, UiDesign.Palette p) {
        Context ctx = host.getContext();
        boolean isRtl = host.isRtl();

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setMinimumHeight(dp(52));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);

        TextView titleTv = new TextView(ctx);
        titleTv.setText(entry.title);
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        titleTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        if (entry.subtitle != null && !entry.subtitle.isEmpty()) {
            TextView subTv = new TextView(ctx);
            subTv.setText(entry.subtitle);
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            subTv.setMaxLines(2);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            subTv.setGravity(isRtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(2f);
            textCol.addView(subTv, subLp);
        }

        String pathText = entry.sectionTitle != null && !entry.sectionTitle.isEmpty()
                && !entry.sectionTitle.equals(entry.tabTitle)
                ? entry.tabTitle + " \u00B7 " + entry.sectionTitle
                : entry.tabTitle;
        TextView pathBadge = new TextView(ctx);
        pathBadge.setText(pathText);
        pathBadge.setTextColor(p.tokens.accentText);
        pathBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        pathBadge.setTypeface(AndroidHelpers.mediumTypeface());
        pathBadge.setSingleLine(true);
        pathBadge.setMaxWidth(dp(135));
        pathBadge.setEllipsize(TextUtils.TruncateAt.END);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(p.accentSoft);
        badgeBg.setCornerRadius(dp(8));
        pathBadge.setBackground(badgeBg);
        pathBadge.setPadding(dp(8), dp(3.5f), dp(8), dp(3.5f));

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (isRtl) {
            badgeLp.rightMargin = dp(10);
            row.addView(pathBadge, badgeLp);
            row.addView(textCol, textLp);
        } else {
            textLp.rightMargin = dp(10);
            row.addView(textCol, textLp);
            row.addView(pathBadge, badgeLp);
        }

        row.setOnClickListener(v -> navigateToSearchResult(entry));
        return row;
    }

    private void navigateToSearchResult(SettingsSearchIndex.Entry entry) {
        if (entry == null) return;
        closeSearch();

        Runnable directAction = searchableActions.get(entry.key);
        if (directAction != null) {
            directAction.run();
            return;
        }

        final int targetTab = Math.max(0, Math.min(host.getTabCount() - 1, entry.tabIndex));
        SettingsTabPagerView tabPager = host.getTabPager();
        if (tabPager != null) {
            tabPager.springToTab(targetTab, 0f);
        }
        if (entry.parentKey != null) {
            Runnable openParent = expandableOpenRunners.get(entry.parentKey);
            if (openParent != null) {
                openParent.run();
            }
        }

        final View targetView = searchableRowViews.get(entry.key);
        final ScrollView scroll = host.getTabScrollView(targetTab);
        final LinearLayout container = host.getTabContainer(targetTab);
        final UiDesign.Palette p = host.getCurrentPalette();
        if (targetView == null || scroll == null || container == null) return;

        final Runnable scrollAndPulse = () -> {
            if (!scroll.isAttachedToWindow()) return;
            int relTop = computeRelativeTop(targetView, container);
            int scrollTarget = Math.max(0, relTop - dp(24));
            scroll.smoothScrollTo(0, scrollTarget);
            if (p != null) {
                pulseHighlightRow(targetView, p);
            }
        };

        // Wait for the next layout pass after GONE -> VISIBLE on tabPager / childrenContainer
        // so getTop() reflects actual laid-out coordinates instead of stale 0.
        ViewTreeObserver vto = container.getViewTreeObserver();
        if (vto != null && vto.isAlive()) {
            final boolean[] executed = {false};
            final ViewTreeObserver.OnGlobalLayoutListener[] listenerHolder =
                    new ViewTreeObserver.OnGlobalLayoutListener[1];
            listenerHolder[0] = () -> {
                if (executed[0]) return;
                if (targetView.getHeight() <= 0 && targetView.getVisibility() == View.VISIBLE) {
                    return;
                }
                executed[0] = true;
                ViewTreeObserver curVto = container.getViewTreeObserver();
                if (curVto != null && curVto.isAlive()) {
                    curVto.removeOnGlobalLayoutListener(listenerHolder[0]);
                }
                scroll.post(scrollAndPulse);
            };
            vto.addOnGlobalLayoutListener(listenerHolder[0]);
            container.requestLayout();
            scroll.postDelayed(() -> {
                if (!executed[0]) {
                    executed[0] = true;
                    ViewTreeObserver curVto = container.getViewTreeObserver();
                    if (curVto != null && curVto.isAlive()) {
                        curVto.removeOnGlobalLayoutListener(listenerHolder[0]);
                    }
                    scrollAndPulse.run();
                }
            }, 90L);
        } else {
            scroll.post(scrollAndPulse);
        }
    }

    private static int computeRelativeTop(View view, ViewGroup ancestor) {
        int top = 0;
        View current = view;
        while (current != null && current != ancestor) {
            top += current.getTop();
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return top;
    }

    private void pulseHighlightRow(final View target, UiDesign.Palette p) {
        if (target == null || p == null) return;
        Object oldAnim = target.getTag(TAG_HIGHLIGHT_ANIMATOR);
        if (oldAnim instanceof ValueAnimator) {
            ((ValueAnimator) oldAnim).cancel();
        }
        Object storedOrig = target.getTag(TAG_HIGHLIGHT_ORIG_FG);
        if (storedOrig == null) {
            Drawable orig = target.getForeground();
            storedOrig = orig != null ? orig : NO_FOREGROUND_MARKER;
            target.setTag(TAG_HIGHLIGHT_ORIG_FG, storedOrig);
        }
        final Drawable prevFg = storedOrig == NO_FOREGROUND_MARKER ? null : (Drawable) storedOrig;
        final ColorDrawable overlay = new ColorDrawable(Color.argb(
                p.light ? 56 : 78,
                Color.red(p.accentBlue),
                Color.green(p.accentBlue),
                Color.blue(p.accentBlue)));
        target.setForeground(overlay);

        ValueAnimator anim = ValueAnimator.ofInt(p.light ? 56 : 78, 0);
        anim.setStartDelay(160);
        anim.setDuration(750);
        anim.addUpdateListener(a -> overlay.setAlpha((Integer) a.getAnimatedValue()));
        anim.addListener(new AnimatorListenerAdapter() {
            private void restore() {
                if (target.getTag(TAG_HIGHLIGHT_ANIMATOR) == anim) {
                    target.setTag(TAG_HIGHLIGHT_ANIMATOR, null);
                    target.setTag(TAG_HIGHLIGHT_ORIG_FG, null);
                    target.setForeground(prevFg);
                }
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                restore();
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                restore();
            }
        });
        target.setTag(TAG_HIGHLIGHT_ANIMATOR, anim);
        anim.start();
    }

    private int dp(float v) {
        return AndroidHelpers.dp(host.getContext(), v);
    }

    private final class PullToSearchScrollView extends ScrollView {
        private final View pullTarget;
        private final UiDesign.Palette palette;
        private final int touchSlop;
        private final float maxPullPx;
        private final float triggerPullPx;
        private float downX;
        private float downY;
        private float pullStartY;
        private boolean isPulling;
        private boolean hapticFired;
        private float currentDamped;

        PullToSearchScrollView(Context ctx, View pullTarget, UiDesign.Palette palette) {
            super(ctx);
            this.pullTarget = pullTarget;
            this.palette = palette;
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            this.maxPullPx = dp(PULL_MAX_DP);
            this.triggerPullPx = dp(PULL_TRIGGER_DP);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (isSearchActive) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                isPulling = false;
                hapticFired = false;
                currentDamped = 0f;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (getScrollY() > 0) {
                    downX = ev.getX();
                    downY = ev.getY();
                } else {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    if (dy > touchSlop && dy > Math.abs(dx) * 1.25f) {
                        startPull(ev);
                        return true;
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (isPulling) {
                    finishPull(false);
                    return true;
                }
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (isSearchActive) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                isPulling = false;
                hapticFired = false;
                currentDamped = 0f;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (!isPulling) {
                    if (getScrollY() > 0) {
                        downX = ev.getX();
                        downY = ev.getY();
                    } else {
                        float dx = ev.getX() - downX;
                        float dy = ev.getY() - downY;
                        if (dy > touchSlop && dy > Math.abs(dx) * 1.25f) {
                            startPull(ev);
                        }
                    }
                }
                if (isPulling) {
                    currentDamped = computeDampedPull(ev.getY() - pullStartY, maxPullPx);
                    pullTarget.setTranslationY(currentDamped);
                    boolean ready = currentDamped >= triggerPullPx;
                    if (ready && !hapticFired) {
                        hapticFired = true;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else if (!ready) {
                        hapticFired = false;
                    }
                    updatePullHint(currentDamped, triggerPullPx, palette, ready);
                    return true;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (isPulling) {
                    boolean triggerOpen = (action == MotionEvent.ACTION_UP) && (currentDamped >= triggerPullPx);
                    finishPull(triggerOpen);
                    return true;
                }
            }
            return super.onTouchEvent(ev);
        }

        private void startPull(MotionEvent ev) {
            isPulling = true;
            pullStartY = ev.getY();
            hapticFired = false;
            currentDamped = 0f;
            pullTarget.animate().cancel();
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            MotionEvent cancel = MotionEvent.obtain(ev);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);
            cancel.recycle();
        }

        private void finishPull(boolean openAfterSnap) {
            isPulling = false;
            currentDamped = 0f;
            hidePullHint();
            pullTarget.animate()
                    .translationY(0f)
                    .setDuration(180)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
            if (openAfterSnap) {
                openSearch();
            }
        }

        void resetPullState() {
            isPulling = false;
            hapticFired = false;
            currentDamped = 0f;
            pullTarget.animate().cancel();
            pullTarget.setTranslationY(0f);
        }
    }

    private final class SearchOverlayLayout extends FrameLayout {
        private final int touchSlop;
        private final float maxPullPx;
        private final float triggerPullPx;
        private float downRawX;
        private float downRawY;
        private float pullStartRawY;
        private boolean startedInHeader;
        private boolean isPulling;
        private boolean hapticFired;
        private float currentDamped;

        SearchOverlayLayout(Context ctx) {
            super(ctx);
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            this.maxPullPx = dp(PULL_MAX_DP);
            this.triggerPullPx = dp(PULL_TRIGGER_DP);
        }

        void resetPullState() {
            isPulling = false;
            hapticFired = false;
            currentDamped = 0f;
        }

        private boolean canPullDown() {
            return startedInHeader || searchResultsScroll == null || searchResultsScroll.getScrollY() == 0;
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            if (!isSearchActive) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
                startedInHeader = searchHeader != null && ev.getY() <= searchHeader.getBottom();
                isPulling = false;
                hapticFired = false;
                currentDamped = 0f;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (!canPullDown()) {
                    downRawX = ev.getRawX();
                    downRawY = ev.getRawY();
                } else {
                    float dx = ev.getRawX() - downRawX;
                    float dy = ev.getRawY() - downRawY;
                    if (dy > touchSlop && dy > Math.abs(dx) * 1.25f) {
                        startPull(ev);
                        return true;
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (isPulling) {
                    finishPull(false);
                    return true;
                }
            }
            return super.onInterceptTouchEvent(ev);
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            if (!isSearchActive) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
                startedInHeader = searchHeader != null && ev.getY() <= searchHeader.getBottom();
                isPulling = false;
                hapticFired = false;
                currentDamped = 0f;
                return true;
            } else if (action == MotionEvent.ACTION_MOVE) {
                if (!isPulling && canPullDown()) {
                    float dx = ev.getRawX() - downRawX;
                    float dy = ev.getRawY() - downRawY;
                    if (dy > touchSlop && dy > Math.abs(dx) * 1.25f) {
                        startPull(ev);
                    }
                }
                if (isPulling) {
                    currentDamped = computeDampedPull(ev.getRawY() - pullStartRawY, maxPullPx);
                    float progress = Math.max(0f, Math.min(1f, currentDamped / triggerPullPx));
                    applyPullProgress(currentDamped, progress);
                    boolean ready = currentDamped >= triggerPullPx;
                    if (ready && !hapticFired) {
                        hapticFired = true;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else if (!ready) {
                        hapticFired = false;
                    }
                    return true;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (isPulling) {
                    boolean triggerClose = (action == MotionEvent.ACTION_UP) && (currentDamped >= triggerPullPx);
                    finishPull(triggerClose);
                    return true;
                }
            }
            return super.onTouchEvent(ev);
        }

        private void startPull(MotionEvent ev) {
            isPulling = true;
            float existingY = Math.max(0f, getTranslationY());
            float existingRaw = existingY > 0f && existingY < maxPullPx * 0.98f
                    ? (float) (-maxPullPx * 1.35f * Math.log(1f - existingY / maxPullPx))
                    : 0f;
            pullStartRawY = ev.getRawY() - existingRaw;
            currentDamped = existingY;
            hapticFired = existingY >= triggerPullPx;
            hideSearchKeyboard();
            searchAnimGeneration++;
            cancelSearchAnimations();
            LinearLayout normalHeader = host.getNormalHeader();
            SettingsTabPagerView tabPager = host.getTabPager();
            if (normalHeader != null && normalHeader.getVisibility() != View.VISIBLE) {
                normalHeader.setVisibility(View.VISIBLE);
                normalHeader.setAlpha(0f);
            }
            if (tabPager != null && tabPager.getVisibility() != View.VISIBLE) {
                tabPager.setVisibility(View.VISIBLE);
                tabPager.setAlpha(0f);
                tabPager.setTranslationY(0f);
            }
            if (existingY > 0f) {
                applyPullProgress(existingY, Math.min(1f, existingY / triggerPullPx));
            }
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
        }

        private void applyPullProgress(float damped, float progress) {
            setTranslationY(damped);
            setAlpha(1f - 0.65f * progress);
            float scale = 1f - 0.03f * progress;
            setScaleX(scale);
            setScaleY(scale);
            LinearLayout normalHeader = host.getNormalHeader();
            SettingsTabPagerView tabPager = host.getTabPager();
            if (normalHeader != null) {
                normalHeader.setAlpha(progress);
            }
            if (tabPager != null) {
                tabPager.setAlpha(progress);
                tabPager.setTranslationY(damped * 0.45f);
            }
        }

        private void finishPull(boolean closeAfterSnap) {
            isPulling = false;
            float releasedDamped = currentDamped;
            currentDamped = 0f;
            final int gen = ++searchAnimGeneration;
            DecelerateInterpolator interp = new DecelerateInterpolator();
            LinearLayout normalHeader = host.getNormalHeader();
            SettingsTabPagerView tabPager = host.getTabPager();
            if (closeAfterSnap) {
                isSearchActive = false;
                hideSearchKeyboard();
                if (searchInput != null) {
                    searchInput.clearFocus();
                }
                animate()
                        .alpha(0f)
                        .translationY(releasedDamped + dp(24))
                        .scaleX(0.95f)
                        .scaleY(0.95f)
                        .setDuration(160)
                        .setInterpolator(interp)
                        .withEndAction(() -> {
                            if (gen != searchAnimGeneration) return;
                            resetSearchOverlayHidden();
                        })
                        .start();
                if (normalHeader != null) {
                    normalHeader.animate().alpha(1f).setDuration(160).setInterpolator(interp).start();
                }
                if (tabPager != null) {
                    tabPager.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(interp).start();
                }
            } else {
                animate()
                        .alpha(1f)
                        .translationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(180)
                        .setInterpolator(interp)
                        .start();
                if (normalHeader != null) {
                    normalHeader.animate().alpha(0f).setDuration(180).setInterpolator(interp).start();
                }
                if (tabPager != null) {
                    tabPager.animate()
                            .alpha(0f)
                            .translationY(0f)
                            .setDuration(180)
                            .setInterpolator(interp)
                            .withEndAction(() -> {
                                if (gen != searchAnimGeneration || !isSearchActive) return;
                                resetUnderlyingHidden();
                            })
                            .start();
                }
            }
        }
    }
}
