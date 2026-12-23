package com.magiii.televipnext.settings;

import android.view.View;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Single bridge installing {@link UiBottomSheet.SheetNavigationHost} for all TeleVip Next settings
 * sheets. Opening any sheet through {@link #runInSheetScope} automatically attaches header &amp;
 * option long-press deep-link copying, pre-selects target sub-tabs before present, and runs the
 * post-enter centered scroll + two-beat spotlight highlight inside {@link UiBottomSheet#present}.
 */
public final class SettingsSheetNavigationHost implements UiBottomSheet.SheetNavigationHost {

    private static final SettingsSheetNavigationHost INSTANCE = new SettingsSheetNavigationHost();
    private static volatile boolean installed;

    private static String activeSheetId;
    private static String activeOptionId;

    private SettingsSheetNavigationHost() {}

    public static void install() {
        if (!installed) {
            installed = true;
            UiBottomSheet.setNavigationHost(INSTANCE);
        }
    }

    /**
     * Runs {@code openSheetAction} with a scoped {@code sheetId} and optional {@code optionId}.
     * Nested calls for the same sheet preserve an outer pending {@code optionId} so launchers
     * invoked from deep links or sub-option search results seamlessly pass their target through.
     */
    public static void runInSheetScope(String sheetId, String optionId, Runnable openSheetAction) {
        if (openSheetAction == null) return;
        install();
        String prevSheet = activeSheetId;
        String prevOpt = activeOptionId;
        boolean sameSheet = isSameSheet(sheetId, prevSheet);

        activeSheetId = sheetId;
        if (optionId != null && !optionId.isEmpty()) {
            activeOptionId = optionId;
        } else if (!sameSheet) {
            activeOptionId = null;
        }
        try {
            openSheetAction.run();
        } finally {
            activeSheetId = prevSheet;
            activeOptionId = prevOpt;
        }
    }

    /**
     * Consumes and clears a pending sub-option ID for {@code sheetId} across async PIN/lock
     * gates (e.g. Hidden Chats or Vault lock prompts) without leaking it to unrelated sheets.
     */
    public static String consumePendingOption(String sheetId) {
        if (!isSameSheet(sheetId, activeSheetId)) return null;
        String opt = activeOptionId;
        activeOptionId = null;
        return opt;
    }

    private static boolean isSameSheet(String a, String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }

    @Override
    public UiBottomSheet.SheetSession onSheetCreated(UiBottomSheet sheet) {
        String id = activeSheetId;
        if (sheet == null || id == null || id.isEmpty()) {
            return null;
        }
        String opt = activeOptionId;
        activeOptionId = null;
        return new Session(sheet, id, opt);
    }

    private static final class Session implements UiBottomSheet.SheetSession {
        private final UiBottomSheet sheet;
        private final String sheetId;
        private final String targetOptionId;

        private final Map<String, View> optionViews = new HashMap<>();
        private final Map<String, Runnable> optionActions = new HashMap<>();
        private final Map<String, Integer> optionTabs = new HashMap<>();
        private boolean presented;

        Session(UiBottomSheet sheet, String sheetId, String targetOptionId) {
            this.sheet = sheet;
            this.sheetId = sheetId;
            this.targetOptionId = targetOptionId;
        }

        @Override
        public void bindSheetRoot(View view) {
            if (view == null) return;
            SettingsDeepLinkHooks.attachCopyLongClick(
                    view, sheet.getActivity(), sheetId, Translator.get(sheetId), sheet::showToast);
        }

        @Override
        public void bindOption(View view, String optionId, String displayTitle) {
            if (view == null || optionId == null || optionId.isEmpty()) return;
            optionViews.put(optionId.toLowerCase(Locale.ROOT), view);
            SettingsDeepLinkHooks.attachCopyOptionLongClick(
                    view, sheet.getActivity(), sheetId, optionId, displayTitle, sheet::showToast);
        }

        @Override
        public void bindAction(View rowOrNull, String optionId, String displayTitle, Runnable action) {
            if (optionId == null || optionId.isEmpty()) return;
            if (rowOrNull != null) {
                SettingsDeepLinkHooks.attachCopyOptionLongClick(
                        rowOrNull, sheet.getActivity(), sheetId, optionId, displayTitle, sheet::showToast);
            }
            if (action != null) {
                optionActions.put(optionId.toLowerCase(Locale.ROOT), action);
            }
        }

        @Override
        public void bindTab(int tabIndex, String tabId) {
            if (tabIndex < 0 || tabId == null || tabId.isEmpty()) return;
            optionTabs.put(tabId.toLowerCase(Locale.ROOT), tabIndex);
        }

        @Override
        public void clearBindings() {
            optionViews.clear();
            optionActions.clear();
            optionTabs.clear();
        }

        @Override
        public String getTargetOptionId() {
            return presented ? null : targetOptionId;
        }

        @Override
        public void prepareBeforePresent() {
            if (presented || targetOptionId == null || targetOptionId.isEmpty()) return;
            String key = targetOptionId.toLowerCase(Locale.ROOT);
            View targetView = optionViews.get(key);
            if (targetView != null) {
                UiSheetComponents.ensureAncestorsExpanded(targetView);
                sheet.selectTabContainingView(targetView, false);
                return;
            }
            Integer targetTab = optionTabs.get(key);
            if (targetTab != null) {
                sheet.selectTab(targetTab, false);
            }
        }

        @Override
        public void onPresented() {
            if (presented) return;
            presented = true;
            if (targetOptionId == null || targetOptionId.isEmpty()) return;

            final String key = targetOptionId.toLowerCase(Locale.ROOT);
            final Runnable targetAction = optionActions.get(key);
            if (targetAction != null) {
                MainThread.post(() -> {
                    if (sheet.dialog != null && sheet.dialog.isShowing()
                            && sheet.getActivity() != null && !sheet.getActivity().isFinishing()) {
                        targetAction.run();
                    }
                });
                return;
            }

            final View targetView = optionViews.get(key);
            if (targetView != null) {
                sheet.addOnEnterSettledListener(() -> {
                    if (sheet.dialog == null || !sheet.dialog.isShowing()) return;
                    UiSheetComponents.ensureAncestorsExpanded(targetView);
                    UiDesign.Palette p = sheet.getPalette();
                    sheet.scrollToViewCentered(targetView, true, () -> {
                        if (sheet.dialog != null && sheet.dialog.isShowing() && p != null) {
                            SettingsDeepLinkHooks.pulseHighlightView(targetView, p);
                        }
                    });
                });
                return;
            }

            if (!optionTabs.containsKey(key)) {
                sheet.addOnEnterSettledListener(() -> {
                    if (sheet.dialog != null && sheet.dialog.isShowing()) {
                        sheet.showToast(Translator.get(Keys.SettingsLinkUnavailable));
                    }
                });
            }
        }
    }
}
