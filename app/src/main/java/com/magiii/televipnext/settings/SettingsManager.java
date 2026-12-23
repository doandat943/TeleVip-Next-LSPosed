package com.magiii.televipnext.settings;

import com.magiii.televipnext.settings.host.TeleVipNextFragmentFactory;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;

import com.magiii.televipnext.xposed.ReflectHelper;

public class SettingsManager {

    private static volatile SettingsController activeController;

    public static SettingsController getSettingsController() {
        return activeController;
    }

    public static void init(SettingsController settingsController) {
        activeController = settingsController;

        Class<?> SettingsActivityClass = ReflectHelper.findClassIfExists(
                Obfuscate.getClassName("org.telegram.ui.SettingsActivity"),
                Utils.classLoader
        );

        Class<?> SettingsActivity$SettingCell$FactoryClass = ReflectHelper.findClassIfExists(
                Obfuscate.getClassName("org.telegram.ui.SettingsActivity$SettingCell$Factory"),
                Utils.classLoader
        );

        SettingsHook settings = new SettingsHook();
        if (SettingsActivityClass != null && SettingsActivity$SettingCell$FactoryClass != null) {
            settings.newSettings(SettingsActivityClass, SettingsActivity$SettingCell$FactoryClass, settingsController);
        }
        // Always wire side-drawer and Classic ProfileActivity Settings independently: hybrid clients
        // such as Forkgram Classic ship upstream SettingsActivity in DEX while routing Settings UX
        // through DrawerLayoutAdapter and ProfileActivity (Classic Settings mode).
        settings.oldSettings(settingsController);
        ClassicProfileSettingsHook.init(settingsController);
        TeleVipNextFragmentFactory.prewarmAsync();
    }

}
