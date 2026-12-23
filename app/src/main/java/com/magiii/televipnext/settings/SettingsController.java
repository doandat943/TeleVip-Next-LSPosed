package com.magiii.televipnext.settings;

import android.app.Activity;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.settings.host.TeleVipNextFragmentFactory;
import com.magiii.televipnext.settings.ui.SettingsActivity;
import com.magiii.televipnext.updater.ui.UpdateBanner;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.ref.WeakReference;

/**
 * Presents TeleVip Next Settings as a native Telegram {@code BaseFragment}
 * inside {@code ActionBarLayout} using {@link TeleVipNextFragmentFactory}.
 */
public class SettingsController {

    private WeakReference<SettingsActivity> activeUiRef;

    public SettingsController() {}

    public void openView() {
        openViewInternal(null, null);
    }

    public void openView(String initialCreditsDestination) {
        openViewInternal(initialCreditsDestination, null);
    }

    /**
     * Opens TeleVip Next Settings and navigates directly to the specified setting/feature key
     * (switching tab, expanding parent if needed, scrolling, and pulsing highlight — or opening
     * the corresponding Credits destination).
     */
    public void openSettingByKey(String settingKey) {
        String normalized = SettingsDeepLink.normalizeTargetKey(settingKey);
        openViewInternal(null, normalized);
    }

    public void openWelcomeScreen() {
        SettingsActivity current = activeUiRef != null ? activeUiRef.get() : null;
        if (current != null && current.isViewAttached()) {
            current.showWelcomeScreen();
        }
    }

    private void openViewInternal(String initialCreditsDestination, String initialSettingKey) {
        try {
            Activity act = Utils.getCurrentActivity();
            if (act == null) return;

            SettingsActivity current = activeUiRef != null ? activeUiRef.get() : null;
            if (current != null && current.isViewAttached()) {
                if (initialSettingKey != null && !initialSettingKey.isEmpty()) {
                    current.navigateToSettingKey(initialSettingKey, false);
                } else if (initialCreditsDestination != null && !initialCreditsDestination.isEmpty()) {
                    current.openCreditsDestination(initialCreditsDestination);
                }
                return;
            }

            final SettingsActivity ui = new SettingsActivity(act);
            final String[] pendingDest = {initialCreditsDestination};
            final String[] pendingKey = {initialSettingKey};
            final Object[] fragHolder = new Object[1];
            Runnable runPendingNavigation = () -> {
                if (pendingKey[0] != null && !pendingKey[0].isEmpty()) {
                    String key = pendingKey[0];
                    pendingKey[0] = null;
                    pendingDest[0] = null;
                    ui.navigateToSettingKey(key, true);
                } else if (pendingDest[0] != null && !pendingDest[0].isEmpty()) {
                    String dest = pendingDest[0];
                    pendingDest[0] = null;
                    ui.openCreditsDestination(dest);
                }
            };
            ui.setOnWelcomeUnlocked(() -> {
                Activity a = Utils.getCurrentActivity();
                if (a != null) {
                    UpdateManager.onTeleVipNextOpened(a);
                    UpdateBanner.bringToFrontIfShown(a);
                }
                runPendingNavigation.run();
            });

            TeleVipNextFragmentFactory.Callbacks callbacks = new TeleVipNextFragmentFactory.Callbacks(
                    ctx -> {
                        View v = ui.createView(() -> requestClose(fragHolder[0], ui));
                        TeleVipNextFragmentFactory.setFragmentView(fragHolder[0], v);
                        activeUiRef = new WeakReference<>(ui);
                        if (!ui.isWelcomeGateActive()) {
                            com.magiii.televipnext.core.utils.MainThread.postDelayed(() -> {
                                if (!ui.isWelcomeGateActive() && !act.isFinishing() && !act.isDestroyed()) {
                                    UpdateManager.onTeleVipNextOpened(act);
                                    UpdateBanner.bringToFrontIfShown(act);
                                }
                            }, 360L);
                            if ((pendingKey[0] != null && !pendingKey[0].isEmpty())
                                    || (pendingDest[0] != null && !pendingDest[0].isEmpty())) {
                                com.magiii.televipnext.core.utils.MainThread.post(runPendingNavigation);
                            }
                        }
                        return v;
                    },
                    invokedInt -> handleBackRequest(ui, invokedInt != 0),
                    ev -> canSwipeBack(ui, ev),
                    () -> {
                        activeUiRef = new WeakReference<>(ui);
                        ui.onHostResume();
                        if (!ui.isWelcomeGateActive()) {
                            UpdateBanner.bringToFrontIfShown(Utils.getCurrentActivity());
                        }
                    },
                    () -> {
                        ui.onHostDestroy();
                        SettingsActivity active = activeUiRef != null ? activeUiRef.get() : null;
                        if (active == ui) {
                            activeUiRef = null;
                        }
                    }
            );

            Object fragment = TeleVipNextFragmentFactory.createFragment(callbacks);
            if (fragment == null) {
                Logger.w("SettingsController.openView(): TeleVipNextFragmentFactory returned null");
                return;
            }
            fragHolder[0] = fragment;

            if (!NativeFeatureNavigator.presentFragment(act, fragment, false, false)) {
                Logger.w("SettingsController.openView(): presentFragment returned false");
            }
        } catch (Throwable e) {
            Logger.e(e);
        }
    }

    private boolean canSwipeBack(SettingsActivity ui, MotionEvent ev) {
        if (ui != null && ui.isWelcomeGateActive()) {
            return !ui.isWelcomeOverlayFromCredits() && ui.canSwipeBack(ev);
        }
        return ui == null || ui.canSwipeBack(ev);
    }

    private boolean handleBackRequest(SettingsActivity ui, boolean invoked) {
        if (ui != null && ui.isWelcomeGateActive()) {
            if (ui.handleBackPress(invoked)) {
                return false;
            }
            if (ui.isWelcomeOverlayFromCredits()) {
                if (invoked) {
                    ui.dismissWelcomeScreen();
                }
                return false;
            }
            return true;
        }
        return ui == null || !ui.handleBackPress(invoked);
    }

    private void requestClose(Object fragment, SettingsActivity ui) {
        if (handleBackRequest(ui, true)) {
            TeleVipNextFragmentFactory.finishFragment(fragment);
        }
    }

    public Context getContext() {
        return Utils.getCurrentActivity();
    }
}
