package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.core.config.ConfigPreferences;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;

/**
 * Shared preference storage and defaults for "Say where a copy came from" customization.
 */
public final class ForwardAttributionConfig {

    private ForwardAttributionConfig() {}

    public static boolean isEnabled() {
        return ConfigPreferences.isInitialized()
                && ConfigPreferences.getBoolean(Keys.ForwardAttribution);
    }

    public static void setEnabled(boolean enabled) {
        ConfigPreferences.putBoolean(Keys.ForwardAttribution, enabled);
    }

    public static boolean getShowSender() {
        return getBoolWithDefault(Keys.CopyAttrSender, true);
    }

    public static void setShowSender(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrSender, v);
    }

    public static boolean getShowChat() {
        return getBoolWithDefault(Keys.CopyAttrChat, true);
    }

    public static void setShowChat(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrChat, v);
    }

    public static boolean getShowMsgId() {
        return getBoolWithDefault(Keys.CopyAttrMessageId, true);
    }

    public static void setShowMsgId(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrMessageId, v);
    }

    public static boolean getShowDate() {
        return getBoolWithDefault(Keys.CopyAttrDate, true);
    }

    public static void setShowDate(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrDate, v);
    }

    public static boolean getShowTime() {
        return getBoolWithDefault(Keys.CopyAttrTime, true);
    }

    public static void setShowTime(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrTime, v);
    }

    public static boolean getClickableLinks() {
        return getBoolWithDefault(Keys.CopyAttrLinks, true);
    }

    public static void setClickableLinks(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrLinks, v);
    }

    public static int getPrefixStyle() {
        return getIntClamped(Keys.CopyAttrPrefix, ForwardAttributionFormatter.PREFIX_FORWARDED, ForwardAttributionFormatter.PREFIX_NONE);
    }

    public static void setPrefixStyle(int v) {
        ConfigPreferences.putInt(Keys.CopyAttrPrefix, v);
    }

    public static int getTextStyle() {
        return getIntClamped(Keys.CopyAttrStyle, ForwardAttributionFormatter.STYLE_ITALIC, ForwardAttributionFormatter.STYLE_PLAIN);
    }

    public static void setTextStyle(int v) {
        ConfigPreferences.putInt(Keys.CopyAttrStyle, v);
    }

    public static int getPosition() {
        return getIntClamped(Keys.CopyAttrPosition, ForwardAttributionFormatter.POS_TOP, ForwardAttributionFormatter.POS_BOTTOM);
    }

    public static void setPosition(int v) {
        ConfigPreferences.putInt(Keys.CopyAttrPosition, v);
    }

    public static int getSpacing() {
        return getIntClamped(Keys.CopyAttrSpacing, ForwardAttributionFormatter.SPACING_BLANK_LINE, ForwardAttributionFormatter.SPACING_NEWLINE);
    }

    public static void setSpacing(int v) {
        ConfigPreferences.putInt(Keys.CopyAttrSpacing, v);
    }

    public static int getDefaultForwardMode() {
        return getIntClamped(
                Keys.CopyAttrDefaultMode,
                ForwardAttributionFormatter.DEFAULT_MODE_ASK,
                ForwardAttributionFormatter.DEFAULT_MODE_HIDE_SENDER);
    }

    public static void setDefaultForwardMode(int v) {
        ConfigPreferences.putInt(Keys.CopyAttrDefaultMode, v);
    }

    public static boolean getServerFastForward() {
        return getBoolWithDefault(Keys.CopyAttrServerFastForward, false);
    }

    public static void setServerFastForward(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrServerFastForward, v);
    }

    public static boolean getDefaultHideSender() {
        return getBoolWithDefault(Keys.CopyAttrHideSender, false);
    }

    public static void setDefaultHideSender(boolean v) {
        ConfigPreferences.putBoolean(Keys.CopyAttrHideSender, v);
    }

    public static String getForwardedPrefixLabel() {
        return Translator.getOrDefault(
                Keys.CopyAttrPrefixForwarded,
                ForwardAttributionFormatter.DEFAULT_PREFIX_FORWARDED);
    }

    public static String getFromPrefixLabel() {
        return Translator.getOrDefault(
                Keys.CopyAttrPrefixFrom,
                ForwardAttributionFormatter.DEFAULT_PREFIX_FROM);
    }

    public static ForwardAttributionFormatter.Config load() {
        return new ForwardAttributionFormatter.Config(
                isEnabled(),
                getShowSender(),
                getShowChat(),
                getShowMsgId(),
                getShowDate(),
                getShowTime(),
                getClickableLinks(),
                getPrefixStyle(),
                getTextStyle(),
                getPosition(),
                getSpacing(),
                getForwardedPrefixLabel(),
                getFromPrefixLabel(),
                getServerFastForward());
    }

    private static boolean getBoolWithDefault(String key, boolean defaultValue) {
        if (!ConfigPreferences.isInitialized() || !ConfigPreferences.contains(key)) {
            return defaultValue;
        }
        return ConfigPreferences.getBoolean(key);
    }

    private static int getIntClamped(String key, int min, int max) {
        if (!ConfigPreferences.isInitialized() || !ConfigPreferences.contains(key)) {
            return min;
        }
        int v = ConfigPreferences.getInt(key);
        return Math.max(min, Math.min(max, v));
    }
}
