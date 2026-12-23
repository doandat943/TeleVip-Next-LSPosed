package com.magiii.televipnext;

import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.DiagnosticLogBuffer;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.settings.SettingsManager;
import com.magiii.televipnext.settings.SettingsController;

public class TeleVipNext {
    
    public static void startHook() {
        long t0 = System.currentTimeMillis();
        DiagnosticLogBuffer.installCrashHandler();

        int failed = 0;
        if (!runSafe("ObfuscationManager.initRuntimeResolver", ObfuscationManager::initRuntimeResolver)) failed++;
        runSafe("ConfigPreferences.init", () -> {
            if (!ConfigPreferences.isInitialized()) {
                ConfigPreferences.init();
            }
        });
        if (!runSafe("Translator.init", Translator::init)) failed++;

        SettingsController settingsController = new SettingsController();

        if (!runSafe("ConfigManager.loadAndRead", ConfigManager::loadAndRead)) failed++;
        if (!runSafe("SettingsManager.init", () -> SettingsManager.init(settingsController))) failed++;

        long elapsedMs = Math.max(0L, System.currentTimeMillis() - t0);
        DiagnosticLogBuffer.recordBreadcrumbDefault(
                "Startup",
                "Completed in " + elapsedMs + "ms (" + (4 - failed) + "/4 steps OK)");
    }

    private static boolean runSafe(String name, Runnable task) {
        try {
            task.run();
            return true;
        } catch (Throwable e) {
            DiagnosticLogBuffer.recordBreadcrumbDefault("StartupFail", name + " -> " + e.getClass().getSimpleName());
            Logger.w("TeleVip Next startup step failed: " + name);
            Logger.e(e);
            return false;
        }
    }

}
