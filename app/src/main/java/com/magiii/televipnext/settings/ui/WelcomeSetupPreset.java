package com.magiii.televipnext.settings.ui;

import android.content.Context;

import com.magiii.televipnext.core.config.ConfigItem;
import com.magiii.televipnext.core.config.ConfigManager;
import com.magiii.televipnext.core.config.FeatureHookBootstrapper;
import com.magiii.televipnext.core.config.NativeConfigController;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.features.connections.DownloadSpeed;
import com.magiii.televipnext.features.connections.UploadSpeed;
import com.magiii.televipnext.features.media.MediaFileSizeConfig;
import com.magiii.televipnext.features.messages.autosplit.AutoSplitConfig;
import com.magiii.televipnext.features.privacy.PrivacyShieldConfig;
import com.magiii.televipnext.features.privacy.links.CleanLinksConfig;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure domain model and safe applier for the TeleVip Next Welcome Step 2 starter setup profile
 * ({@link SetupMode#KEEP_CURRENT}, {@link SetupMode#FRESH}, and {@link SetupMode#RECOMMENDED}).
 *
 * <p>Only zero-input, everyday, non-restart features live in the recommended bundle; destructive
 * settings, Ghost Mode, AI keys, Vault channel spam, restart-only flags, and unrelated user
 * customizations are never touched.
 */
public final class WelcomeSetupPreset {

    public enum SetupMode {
        KEEP_CURRENT,
        FRESH,
        RECOMMENDED
    }

    enum OptionKind {
        SWITCH,
        PICKER,
        MEDIA_FILE_SIZE,
        CLEAN_LINKS,
        PRIVACY_SHIELD,
        DELETED_MESSAGES,
        AUTO_SPLIT,
        PEER_BADGES
    }

    public static final class PresetOption {
        public final String key;
        public final String categoryKey;
        public final String titleKey;
        public final String descKey;
        public final String valueLabelKey;
        public final int intTargetValue;
        public final boolean isModule;
        final OptionKind kind;

        PresetOption(
                String categoryKey,
                String key,
                String titleKey,
                String descKey,
                String valueLabelKey,
                int intTargetValue,
                boolean isModule,
                OptionKind kind) {
            this.categoryKey = categoryKey;
            this.key = key;
            this.titleKey = titleKey;
            this.descKey = descKey;
            this.valueLabelKey = valueLabelKey;
            this.intTargetValue = intTargetValue;
            this.isModule = isModule;
            this.kind = kind;
        }

        static PresetOption toggle(String categoryKey, String key) {
            return new PresetOption(categoryKey, key, key, key + "Desc", null, -1, false, OptionKind.SWITCH);
        }

        static PresetOption picker(String categoryKey, String key, String valueLabelKey, int intTargetValue) {
            return new PresetOption(categoryKey, key, key, key + "Desc", valueLabelKey, intTargetValue, false, OptionKind.PICKER);
        }

        static PresetOption module(String categoryKey, String key, OptionKind kind) {
            return new PresetOption(categoryKey, key, key, key + "Desc", null, -1, true, kind);
        }
    }

    public static final class ApplyResult {
        public final SetupMode mode;
        public final int changedCount;

        public ApplyResult(SetupMode mode, int changedCount) {
            this.mode = mode;
            this.changedCount = changedCount;
        }
    }

    public static final class SetupSelectionModel {
        private final boolean openedFromCredits;
        private final List<PresetOption> options;
        private final Set<String> nativeProvidedKeys;
        private final Set<String> selectedKeys;
        private SetupMode mode;

        public SetupSelectionModel(
                boolean openedFromCredits,
                List<PresetOption> options,
                Set<String> nativeProvidedKeys) {
            this.openedFromCredits = openedFromCredits;
            this.options = Collections.unmodifiableList(new ArrayList<>(options));
            this.nativeProvidedKeys = new HashSet<>();
            if (nativeProvidedKeys != null) {
                this.nativeProvidedKeys.addAll(nativeProvidedKeys);
            }
            this.selectedKeys = new LinkedHashSet<>();
            for (PresetOption opt : this.options) {
                if (!this.nativeProvidedKeys.contains(opt.key)) {
                    this.selectedKeys.add(opt.key);
                }
            }
            if (openedFromCredits) {
                this.mode = SetupMode.KEEP_CURRENT;
            } else {
                this.mode = this.selectedKeys.isEmpty() ? SetupMode.FRESH : SetupMode.RECOMMENDED;
            }
        }

        public static SetupSelectionModel createDefault(boolean openedFromCredits, Set<String> nativeProvidedKeys) {
            return new SetupSelectionModel(openedFromCredits, getRecommendedOptions(), nativeProvidedKeys);
        }

        public boolean isOpenedFromCredits() {
            return openedFromCredits;
        }

        public SetupMode getMode() {
            return mode;
        }

        public List<PresetOption> getOptions() {
            return options;
        }

        public int size() {
            return options.size();
        }

        public int selectableCount() {
            return options.size() - countNativeProvided();
        }

        public int countNativeProvided() {
            int count = 0;
            for (PresetOption opt : options) {
                if (nativeProvidedKeys.contains(opt.key)) {
                    count++;
                }
            }
            return count;
        }

        public int selectedCount() {
            return selectedKeys.size();
        }

        public boolean isNativeProvided(String key) {
            return nativeProvidedKeys.contains(key);
        }

        public boolean isSelected(String key) {
            return selectedKeys.contains(key) && !nativeProvidedKeys.contains(key);
        }

        public boolean isOptionChecked(String key) {
            return mode == SetupMode.RECOMMENDED && isSelected(key);
        }

        public List<PresetOption> selectedRecommendedOptions() {
            if (mode != SetupMode.RECOMMENDED) {
                return Collections.emptyList();
            }
            List<PresetOption> out = new ArrayList<>();
            for (PresetOption opt : options) {
                if (selectedKeys.contains(opt.key) && !nativeProvidedKeys.contains(opt.key)) {
                    out.add(opt);
                }
            }
            return out;
        }

        public boolean selectMode(SetupMode targetMode) {
            if (targetMode == null) return false;
            if (targetMode == SetupMode.KEEP_CURRENT && !openedFromCredits) {
                return false;
            }
            if (targetMode == SetupMode.RECOMMENDED) {
                if (selectableCount() <= 0) {
                    return false;
                }
                if (selectedKeys.isEmpty()) {
                    for (PresetOption opt : options) {
                        if (!nativeProvidedKeys.contains(opt.key)) {
                            selectedKeys.add(opt.key);
                        }
                    }
                }
            }
            if (this.mode == targetMode) {
                return false;
            }
            this.mode = targetMode;
            return true;
        }

        public boolean toggleOption(String key) {
            if (key == null || nativeProvidedKeys.contains(key)) {
                return false;
            }
            boolean exists = false;
            for (PresetOption opt : options) {
                if (opt.key.equals(key)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                return false;
            }
            if (mode != SetupMode.RECOMMENDED) {
                mode = SetupMode.RECOMMENDED;
                if (!selectedKeys.contains(key)) {
                    selectedKeys.add(key);
                }
                return true;
            }
            if (selectedKeys.contains(key)) {
                selectedKeys.remove(key);
                if (selectedKeys.isEmpty()) {
                    mode = SetupMode.FRESH;
                }
            } else {
                selectedKeys.add(key);
            }
            return true;
        }
    }

    private static final List<PresetOption> RECOMMENDED_OPTIONS;

    static {
        List<PresetOption> list = new ArrayList<>(35);

        // Privacy (5)
        list.add(PresetOption.toggle(Keys.TabPrivacy, Keys.HideSponsoredAds));
        list.add(PresetOption.toggle(Keys.TabPrivacy, Keys.HidePromoBanners));
        list.add(PresetOption.toggle(Keys.TabPrivacy, Keys.HideRecommendations));
        list.add(PresetOption.module(Keys.TabPrivacy, Keys.CleanLinks, OptionKind.CLEAN_LINKS));
        list.add(PresetOption.module(Keys.TabPrivacy, Keys.PrivacyShield, OptionKind.PRIVACY_SHIELD));

        // Chats (11)
        list.add(PresetOption.module(Keys.TabChats, Keys.DeletedMessages, OptionKind.DELETED_MESSAGES));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.EditHistory));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.ShowMessageID));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.ShowForwardedDate));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.ShowOutgoingReadTime));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.UnlockContentSaving));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.EnableSavingStories));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.EnableVoiceMessageSaving));
        list.add(PresetOption.toggle(Keys.TabChats, Keys.KeepDisappearingMedia));
        list.add(PresetOption.module(Keys.TabChats, Keys.MediaFileSize, OptionKind.MEDIA_FILE_SIZE));
        list.add(PresetOption.module(Keys.TabChats, Keys.AutoSplit, OptionKind.AUTO_SPLIT));

        // Appearance (6)
        list.add(PresetOption.toggle(Keys.TabAppearance, Keys.ShowUserID));
        list.add(PresetOption.toggle(Keys.TabAppearance, Keys.ShowProfilePeerInfo));
        list.add(PresetOption.module(Keys.TabAppearance, Keys.PeerBadges, OptionKind.PEER_BADGES));
        list.add(PresetOption.toggle(Keys.TabAppearance, Keys.DisableNumberRounding));
        list.add(PresetOption.toggle(Keys.TabAppearance, Keys.FilterZalgoText));
        list.add(PresetOption.toggle(Keys.TabAppearance, Keys.DisableNextChannel));

        // Tools (13)
        list.add(PresetOption.picker(Keys.TabTools, Keys.DownloadSpeed, Keys.SpeedFast, DownloadSpeed.MODE_FAST));
        list.add(PresetOption.picker(Keys.TabTools, Keys.UploadSpeed, Keys.SpeedFast, UploadSpeed.MODE_FAST));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.LocalPremium));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.UnlimitedPinnedChats));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.UnlimitedFolders));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.UnlimitedFavedStickers));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.CustomDefaultFolder));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.BypassClientRestrictions));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.ProxyPauseOnVpn));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.ShowCallPeerInfo));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.SuppressLanguagePopup));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.QuietContactsNag));
        list.add(PresetOption.toggle(Keys.TabTools, Keys.FixTLError));

        RECOMMENDED_OPTIONS = Collections.unmodifiableList(list);
    }

    private WelcomeSetupPreset() {}

    public static List<PresetOption> getRecommendedOptions() {
        return RECOMMENDED_OPTIONS;
    }

    public static Set<String> readNativeProvidedKeys(Context context) {
        Set<String> provided = new HashSet<>();
        if (context == null || ConfigManager.isAllowNativeClientFeatures()) {
            return provided;
        }
        for (PresetOption opt : RECOMMENDED_OPTIONS) {
            ConfigItem item = ConfigManager.getItem(opt.key);
            if (item == null || !item.hasNativeEquivalent()) {
                continue;
            }
            try {
                if (Boolean.TRUE.equals(NativeConfigController.getNativeEnabled(context, item.getNativeTarget()))) {
                    provided.add(opt.key);
                }
            } catch (Throwable ignored) {
            }
        }
        return provided;
    }

    public static ApplyResult apply(Context context, SetupSelectionModel model) {
        if (model == null) {
            return new ApplyResult(SetupMode.KEEP_CURRENT, 0);
        }
        SetupMode mode = model.getMode();
        if (mode == SetupMode.KEEP_CURRENT) {
            return new ApplyResult(SetupMode.KEEP_CURRENT, 0);
        }

        int changed = 0;
        if (mode == SetupMode.FRESH) {
            if (!model.isOpenedFromCredits()) {
                return new ApplyResult(SetupMode.FRESH, 0);
            }
            for (PresetOption opt : model.getOptions()) {
                if (disableOption(opt)) {
                    changed++;
                }
            }
            if (changed > 0) {
                syncExpandableParents();
                if (!ConfigManager.isTeleVipPaused()) {
                    FeatureHookBootstrapper.syncToggleableFeatures();
                    for (PresetOption opt : model.getOptions()) {
                        FeatureHookBootstrapper.refreshLiveUiForKey(opt.key);
                    }
                }
            }
            return new ApplyResult(SetupMode.FRESH, changed);
        }

        List<PresetOption> selected = model.selectedRecommendedOptions();
        for (PresetOption opt : selected) {
            if (enableOption(opt)) {
                changed++;
            }
        }
        if (changed > 0) {
            syncExpandableParents();
            if (!ConfigManager.isAllowNativeClientFeatures() && context != null) {
                ConfigManager.reconcileMutualExclusion(context);
                syncExpandableParents();
            }
            if (!ConfigManager.isTeleVipPaused()) {
                FeatureHookBootstrapper.syncToggleableFeatures();
                for (PresetOption opt : selected) {
                    FeatureHookBootstrapper.refreshLiveUiForKey(opt.key);
                }
            }
        }
        return new ApplyResult(SetupMode.RECOMMENDED, changed);
    }

    private static boolean enableOption(PresetOption opt) {
        ConfigItem item = ConfigManager.getItem(opt.key);
        if (item == null || !item.isSupported()) {
            return false;
        }
        switch (opt.kind) {
            case MEDIA_FILE_SIZE:
                if (MediaFileSizeConfig.isEnabled()) {
                    return false;
                }
                MediaFileSizeConfig.setEnabled(true);
                return true;
            case CLEAN_LINKS: {
                CleanLinksConfig.State state = CleanLinksConfig.load();
                if (state.enabled) {
                    return false;
                }
                CleanLinksConfig.State next = state.copy();
                next.enabled = true;
                CleanLinksConfig.save(next);
                return true;
            }
            case PRIVACY_SHIELD: {
                PrivacyShieldConfig.State state = PrivacyShieldConfig.load();
                if (state.enabled) {
                    return false;
                }
                PrivacyShieldConfig.State next = state.copy();
                next.enabled = true;
                PrivacyShieldConfig.save(next);
                return true;
            }
            case DELETED_MESSAGES:
                return setDeletedScopes(true);
            case AUTO_SPLIT: {
                AutoSplitConfig.State state = AutoSplitConfig.load();
                if (state.enabled) {
                    return false;
                }
                AutoSplitConfig.State next = state.copy();
                next.enabled = true;
                AutoSplitConfig.save(next);
                return true;
            }
            case PEER_BADGES:
                if (PeerBadgesConfig.isEnabled()) {
                    return false;
                }
                PeerBadgesConfig.setEnabled(true);
                return true;
            case PICKER:
                if (item.getIntValue() == opt.intTargetValue) {
                    return false;
                }
                item.setIntValue(opt.intTargetValue);
                return true;
            case SWITCH:
            default:
                if (item.isEnable()) {
                    return false;
                }
                item.setEnable(true);
                return true;
        }
    }

    private static boolean disableOption(PresetOption opt) {
        ConfigItem item = ConfigManager.getItem(opt.key);
        if (item == null) {
            return false;
        }
        switch (opt.kind) {
            case MEDIA_FILE_SIZE:
                if (!MediaFileSizeConfig.isEnabled()) {
                    return false;
                }
                MediaFileSizeConfig.setEnabled(false);
                return true;
            case CLEAN_LINKS: {
                CleanLinksConfig.State state = CleanLinksConfig.load();
                if (!state.enabled) {
                    return false;
                }
                CleanLinksConfig.State next = state.copy();
                next.enabled = false;
                CleanLinksConfig.save(next);
                return true;
            }
            case PRIVACY_SHIELD: {
                PrivacyShieldConfig.State state = PrivacyShieldConfig.load();
                if (!state.enabled) {
                    return false;
                }
                PrivacyShieldConfig.State next = state.copy();
                next.enabled = false;
                PrivacyShieldConfig.save(next);
                return true;
            }
            case DELETED_MESSAGES:
                return setDeletedScopes(false);
            case AUTO_SPLIT: {
                AutoSplitConfig.State state = AutoSplitConfig.load();
                if (!state.enabled) {
                    return false;
                }
                AutoSplitConfig.State next = state.copy();
                next.enabled = false;
                AutoSplitConfig.save(next);
                return true;
            }
            case PEER_BADGES:
                if (!PeerBadgesConfig.isEnabled()) {
                    return false;
                }
                PeerBadgesConfig.setEnabled(false);
                return true;
            case PICKER:
                if (item.getIntValue() == 0) {
                    return false;
                }
                item.setIntValue(0);
                return true;
            case SWITCH:
            default:
                if (!item.isEnable() || item.isLockedEnabled()) {
                    return false;
                }
                item.setEnable(false);
                return true;
        }
    }

    private static boolean setDeletedScopes(boolean enable) {
        boolean anyChanged = false;
        ConfigItem[] scopes = new ConfigItem[]{
                ConfigManager.showDeletedPrivate,
                ConfigManager.showDeletedGroups
        };
        for (ConfigItem scope : scopes) {
            if (scope == null) {
                continue;
            }
            if (enable) {
                if (scope.isSupported() && !scope.isEnable()) {
                    scope.setEnable(true);
                    anyChanged = true;
                }
            } else {
                if (scope.isEnable() && !scope.isLockedEnabled()) {
                    scope.setEnable(false);
                    anyChanged = true;
                }
            }
        }
        return anyChanged;
    }

    private static void syncExpandableParents() {
        for (ConfigItem item : ConfigManager.getItems()) {
            if (item != null && item.getType() == ConfigItem.EXPANDABLE_SWITCH) {
                item.syncEnableFromChildren();
            }
        }
    }
}
