package com.magiii.televipnext.settings.controller;

import android.app.Activity;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;

import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.settings.NativeFeatureNavigator;
import com.magiii.televipnext.settings.host.TeleVipNextFragmentFactory;
import com.magiii.televipnext.settings.ui.SettingsActivity;
import com.magiii.televipnext.settings.ui.UpdateBanner;
import com.magiii.televipnext.updater.UpdateManager;
import com.magiii.televipnext.utils.Utils;

import java.lang.ref.WeakReference;

/**
 * Presents TeleVip Next Settings as a native Telegram {@code BaseFragment}
 * inside {@code ActionBarLayout} using {@link TeleVipNextFragmentFactory}.
 */
public class SettingsController {

    private WeakReference<SettingsActivity> activeUiRef;

    public SettingsController() {}

    public void openView() {
        try {
            Activity act = Utils.getCurrentActivity();
            if (act == null) return;

            SettingsActivity current = activeUiRef != null ? activeUiRef.get() : null;
            if (current != null && current.isViewAttached()) {
                return;
            }

            final SettingsActivity ui = new SettingsActivity(act);
            final Object[] fragHolder = new Object[1];
            ui.setOnWelcomeUnlocked(() -> {
                Activity a = Utils.getCurrentActivity();
                if (a != null) {
                    UpdateManager.onTeleVipNextOpened(a);
                    UpdateBanner.bringToFrontIfShown(a);
                }
            });

            TeleVipNextFragmentFactory.Callbacks callbacks = new TeleVipNextFragmentFactory.Callbacks(
                    ctx -> {
                        View v = ui.createView(() -> requestClose(fragHolder[0], ui));
                        TeleVipNextFragmentFactory.setFragmentView(fragHolder[0], v);
                        activeUiRef = new WeakReference<>(ui);
                        if (!ui.isWelcomeGateActive()) {
                            UpdateManager.onTeleVipNextOpened(act);
                            UpdateBanner.bringToFrontIfShown(act);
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
            return true;
        }
        return ui == null || ui.canSwipeBack(ev);
    }

    private boolean handleBackRequest(SettingsActivity ui, boolean invoked) {
        if (ui != null && ui.isWelcomeGateActive()) {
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
