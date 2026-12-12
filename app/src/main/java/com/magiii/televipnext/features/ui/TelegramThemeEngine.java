package com.magiii.televipnext.features.ui;

import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.util.SparseIntArray;

import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.design.custom.CustomThemeSpec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.design.tokens.PaletteSource;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Unified live Theme &amp; Surface Engine projecting TeleVip Next's active 3-Axis Design System
 * ({@link SurfaceMaterial}, {@link com.magiii.televipnext.design.tokens.PaletteSource},
 * {@link CustomThemeSpec}, and Pure AMOLED Black) directly onto Telegram's native {@code Theme}
 * color table ({@code Theme.currentColors}) with zero per-frame overhead, WCAG contrast guards,
 * instant live updates via {@link Theme#refreshCurrentThemeColors()}, and 100% clean revert.
 */
public final class TelegramThemeEngine {

    public static final int COLOR_PURE_BLACK = 0xFF000000;
    public static final int COLOR_AMOLED_ELEVATED = 0xFF0B0B0B;
    public static final int COLOR_AMOLED_DIVIDER = 0xFF161616;

    // --- 1. Surface Key Groups (verified against Telegram 13.4+ ThemeColors) ---

    static final Set<String> PRIMARY_SURFACE_KEYS = unmodifiableSet(
            "windowBackgroundWhite",
            "actionBarDefault",
            "actionBarDefaultArchived",
            "actionBarDefaultSearch",
            "chat_messagePanelBackground",
            "chat_emojiPanelBackground",
            "chats_menuBackground",
            "player_background",
            "inappPlayerBackground",
            "navigationBarColor",
            "glass_targetMainTabs",
            "glass_targetMainTopPanel"
    );

    static final Set<String> ACTION_BAR_KEYS = unmodifiableSet(
            "actionBarDefault",
            "actionBarDefaultArchived",
            "actionBarDefaultSearch"
    );

    static final Set<String> SECONDARY_SURFACE_KEYS = unmodifiableSet(
            "windowBackgroundGray",
            "windowBackgroundUnchecked",
            "chat_emojiSearchBackground",
            "dialogSearchBackground",
            "graySection",
            "chats_pinnedOverlay",
            "actionBarActionModeDefault",
            "actionBarActionModeDefaultTop",
            "chat_topPanelBackground"
    );

    static final Set<String> ELEVATED_SURFACE_KEYS = unmodifiableSet(
            "dialogBackground",
            "dialogBackgroundGray"
    );

    static final Set<String> DIVIDER_KEYS = unmodifiableSet(
            "divider",
            "windowBackgroundGrayShadow",
            "windowBackgroundWhiteGrayLine",
            "chat_messagePanelShadow",
            "chat_emojiPanelShadowLine"
    );

    // Extra keys darkened only by AMOLED Black (never shifted in light mode)
    static final Set<String> AMOLED_EXTRA_PURE_BLACK_KEYS = unmodifiableSet(
            "listSelectorSDK21"
    );

    // --- 2. Accent & Control Key Groups ---

    static final Set<String> ACCENT_FILL_KEYS = unmodifiableSet(
            "chats_actionBackground",
            "chats_unreadCounter",
            "topics_unreadCounter",
            "chats_tabUnreadActiveBackground",
            "chat_goDownButtonCounterBackground",
            "chats_verifiedBackground",
            "profile_verifiedBackground",
            "contacts_inviteBackground",
            "share_linkBackground",
            "location_actionBackground",
            "location_sendLocationBackground",
            "location_sendLiveLocationBackground",
            "windowBackgroundChecked",
            "checkbox",
            "checkboxSquareBackground",
            "dialogCheckboxSquareBackground",
            "dialogRoundCheckBox",
            "chat_attachCheckBoxBackground",
            "radioBackgroundChecked",
            "dialogRadioBackgroundChecked",
            "switchTrackChecked",
            "switch2TrackChecked",
            "switchTrackBlueChecked",
            "switchTrackBlueThumbChecked",
            "player_progress",
            "dialogLineProgress",
            "chat_inFileBackground",
            "chat_inContactBackground",
            "chat_inLocationBackground",
            "chat_inAudioSeekbarFill",
            "chat_inVoiceSeekbarFill",
            "chat_inLoader",
            "chat_inLoaderPhoto"
    );

    /**
     * Accent FAB/button fills on which Telegram draws hardcoded white glyphs (e.g. Profile Camera
     * FAB, Settings {@code d0a.K} avatar camera badge, and Chat Voice Mic FAB). Always clamped to
     * WCAG &gt;= 4.5:1 against white so bright dark-mode pastel accents never wash out the icon.
     */
    static final Set<String> WHITE_GLYPH_ACCENT_FILL_KEYS = unmodifiableSet(
            "profile_actionBackground",
            "featuredStickers_addButton",
            "featuredStickers_addButton2",
            "chat_messagePanelVoiceBackground",
            "chat_recordedVoiceBackground"
    );

    static final Set<String> WHITE_GLYPH_ACCENT_PRESSED_KEYS = unmodifiableSet(
            "profile_actionPressedBackground",
            "featuredStickers_addButtonPressed",
            "chat_messagePanelVoicePressed",
            "chat_recordedVoiceDarkerBackground"
    );

    static final Set<String> ACCENT_PRESSED_FILL_KEYS = unmodifiableSet(
            "chats_actionPressedBackground",
            "location_actionPressedBackground",
            "chat_inFileBackgroundSelected",
            "chat_inLoaderSelected"
    );

    static final Set<String> ACCENT_ON_FILL_KEYS = unmodifiableSet(
            "chats_actionIcon",
            "profile_actionIcon",
            "chats_unreadCounterText",
            "chat_goDownButtonCounter",
            "checkboxCheck",
            "checkboxSquareCheck",
            "dialogCheckboxSquareCheck",
            "dialogRoundCheckBoxCheck",
            "chat_attachCheckBoxCheck",
            "chats_verifiedCheck",
            "profile_verifiedCheck",
            "featuredStickers_addedIcon",
            "windowBackgroundCheckText"
    );

    static final Set<String> ACCENT_TEXT_KEYS = unmodifiableSet(
            "actionBarTabActiveText",
            "actionBarTabLine",
            "glass_tabSelected",
            "glass_tabSelectedText",
            "profile_tabSelectedText",
            "profile_tabSelectedLine",
            "chat_attachActiveTab",
            "chat_emojiPanelIconSelected",
            "chat_emojiPanelStickerPackSelectorLine",
            "chat_messagePanelSend",
            "chat_messagePanelCursor",
            "chat_replyPanelLine",
            "chat_replyPanelName",
            "chat_replyPanelIcons",
            "chat_topPanelLine",
            "chat_topPanelTitle",
            "chats_actionMessage",
            "chats_nameMessage",
            "chats_nameMessageArchived",
            "chats_nameMessage_threeLines",
            "chats_nameMessageArchived_threeLines",
            "chats_sentCheck",
            "chats_sentReadCheck",
            "chats_pinnedIcon",
            "chats_menuItemCheck",
            "dialogButton",
            "dialogTextBlue",
            "dialogTextBlue2",
            "dialogTextBlue4",
            "dialogTextLink",
            "dialogGiftsTabText",
            "player_buttonActive",
            "windowBackgroundWhiteBlueButton",
            "windowBackgroundWhiteBlueHeader",
            "windowBackgroundWhiteBlueIcon",
            "windowBackgroundWhiteBlueText",
            "windowBackgroundWhiteBlueText2",
            "windowBackgroundWhiteBlueText3",
            "windowBackgroundWhiteBlueText4",
            "windowBackgroundWhiteBlueText5",
            "windowBackgroundWhiteBlueText6",
            "windowBackgroundWhiteBlueText7",
            "windowBackgroundWhiteValueText",
            "windowBackgroundWhiteLinkText",
            "windowBackgroundWhiteInputFieldActivated",
            "chat_messageLinkIn",
            "chat_inReplyLine",
            "chat_inReplyNameText",
            "chat_inSiteNameText",
            "chat_inForwardedNameText",
            "chat_inViaBotNameText",
            "chat_inQuote",
            "chat_inPreviewLine",
            "chat_inAudioTitleText"
    );

    static final Set<String> ACCENT_WASH_KEYS = unmodifiableSet(
            "chat_textSelectBackground",
            "chat_linkSelectBackground",
            "dialogLinkSelection",
            "windowBackgroundWhiteLinkSelection",
            "chat_inTextSelectionHighlight",
            "chat_inReactionButtonBackground",
            "chat_emojiPanelStickerPackSelector",
            "actionBarTabSelector",
            "dialogButtonSelector",
            "chat_selectedBackground"
    );

    // --- 3. Message Bubble Key Groups ---

    static final Set<String> OUT_BUBBLE_ACCENT_KEYS = unmodifiableSet(
            "chat_outSentCheck",
            "chat_outSentCheckRead",
            "chat_outReplyLine",
            "chat_outReplyLine2",
            "chat_outReplyNameText",
            "chat_outAudioSeekbarFill",
            "chat_outVoiceSeekbarFill",
            "chat_messageLinkOut",
            "chat_outQuote",
            "chat_outPreviewLine",
            "chat_outFileBackground",
            "chat_outLoader",
            "chat_outViaBotNameText",
            "chat_outForwardedNameText",
            "chat_outSiteNameText"
    );

    private static volatile Handler mainHandler;
    private static final ThreadLocal<Boolean> IN_REFRESH = new ThreadLocal<>();

    private static volatile boolean initialized = false;
    private static volatile boolean hookedApplyCommon = false;
    private static volatile boolean hookedGetColorFromTable = false;
    private static volatile Map<Integer, String> cachedIdToName;
    private static volatile Map<String, Integer> cachedNameToId;
    private static volatile Field cachedCurrentColorsField;
    private static volatile boolean currentColorsFieldLookupDone;
    private static volatile SparseIntArray cachedCurrentColorsRef;
    private static volatile SparseIntArray activeOverrideMap;
    private static volatile boolean activeOverrideIsDark = false;
    private static volatile Boolean lastObservedDark = null;
    private static volatile String lastThemeSignature = "";
    private static Runnable pendingRefreshRunnable;

    private static final Object PRISTINE_LOCK = new Object();
    private static SparseIntArray pristineColorsTarget;
    private static SparseIntArray pristineOriginalValues;
    private static Set<Integer> pristineInsertedKeys;

    private TelegramThemeEngine() {}

    public static boolean isAnyTelegramThemeActive(DesignConfig.State st, boolean isDark) {
        if (st == null) return false;
        if (st.amoledBlackTelegram && isDark) return true;
        return st.applyThemeToTelegram
                && (st.telegramThemeAccents || st.telegramThemeSurfaces || st.telegramThemeBubbles);
    }

    /**
     * Pure-Java, unit-testable color resolver deciding how a Telegram Theme color key should be
     * transformed for the active {@link ColorTokens}, {@link DesignConfig.State}, and dark/light mode.
     * Returns {@code null} when the key must keep Telegram's original theme color.
     */
    public static Integer resolveColorOverride(
            String keyName,
            int originalColor,
            ColorTokens tokens,
            DesignConfig.State state,
            boolean isDark) {
        return resolveColorOverrideWithSurface(keyName, originalColor, tokens, state, isDark, null);
    }

    private static Integer resolveColorOverrideWithSurface(
            String keyName,
            int originalColor,
            ColorTokens tokens,
            DesignConfig.State state,
            boolean isDark,
            SurfacePalette precomputedSp) {
        if (keyName == null || keyName.isEmpty() || state == null) return null;
        int alpha = (originalColor >>> 24) & 0xFF;
        if (alpha == 0) return null;

        // Protect popup/submenu surfaces and core readable body text from unintentional overrides
        if (keyName.contains("Submenu") || keyName.contains("Popup")) {
            return null;
        }

        boolean amoledActive = state.amoledBlackTelegram && isDark;
        boolean themeActive = state.applyThemeToTelegram && tokens != null;

        // 1. AMOLED Pure Black surfaces (Dark themes only; layers cleanly with accents & bubbles)
        if (amoledActive) {
            boolean preserveAccents = themeActive && state.telegramThemeAccents;
            Integer amoled = resolveAmoledSurface(keyName, alpha, preserveAccents);
            if (amoled != null) {
                return amoled;
            }
        }

        if (!themeActive) {
            return null;
        }

        SurfacePalette sp = precomputedSp != null ? precomputedSp : computeSurfacePalette(tokens, isDark, amoledActive);

        // 2. Material Tonal Surfaces
        if (state.telegramThemeSurfaces) {
            if (ACTION_BAR_KEYS.contains(keyName)) {
                int target;
                if (!isDark && ContrastGuard.relativeLuminance(originalColor) < 0.45) {
                    // Classic Telegram colored ActionBar (white title & icons) -> use WCAG-safe accent
                    target = ContrastGuard.ensureContrast(tokens.accentBlue, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                } else {
                    target = sp.primarySurface;
                }
                return preserveAlpha(target, alpha);
            }
            if (PRIMARY_SURFACE_KEYS.contains(keyName)) {
                return preserveAlpha(sp.primarySurface, alpha);
            }
            if (SECONDARY_SURFACE_KEYS.contains(keyName)) {
                return preserveAlpha(sp.secondarySurface, alpha);
            }
            if (ELEVATED_SURFACE_KEYS.contains(keyName)) {
                return preserveAlpha(sp.elevatedSurface, alpha);
            }
            if (DIVIDER_KEYS.contains(keyName)) {
                return preserveAlpha(sp.dividerColor, alpha);
            }
        }

        // 3. Message Bubbles
        if (state.telegramThemeBubbles) {
            Integer bubbleColor = resolveBubbleColor(keyName, originalColor, alpha, tokens, sp, isDark, amoledActive);
            if (bubbleColor != null) {
                return bubbleColor;
            }
        }

        // 4. Accents, Buttons, Badges, Switches, Tabs & Links
        if (state.telegramThemeAccents) {
            if (WHITE_GLYPH_ACCENT_FILL_KEYS.contains(keyName)) {
                int safeWhiteFill = ContrastGuard.ensureContrast(
                        tokens.accentBlue, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                return preserveAlpha(safeWhiteFill, alpha);
            }
            if (WHITE_GLYPH_ACCENT_PRESSED_KEYS.contains(keyName)) {
                int safeWhiteFill = ContrastGuard.ensureContrast(
                        tokens.accentBlue, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                int pressed = ContrastGuard.ensureContrast(
                        ContrastGuard.blend(safeWhiteFill, 0xFF000000, 0.14f),
                        0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                return preserveAlpha(pressed, alpha);
            }
            if (ACCENT_FILL_KEYS.contains(keyName)) {
                return preserveAlpha(tokens.accentBlue, alpha);
            }
            if (ACCENT_PRESSED_FILL_KEYS.contains(keyName)) {
                int pressed = ContrastGuard.blend(tokens.accentBlue, isDark ? 0xFFFFFFFF : 0xFF000000, 0.14f);
                return preserveAlpha(pressed, alpha);
            }
            if (ACCENT_ON_FILL_KEYS.contains(keyName)) {
                if ("profile_actionIcon".equals(keyName)) {
                    return preserveAlpha(0xFFFFFFFF, alpha);
                }
                return preserveAlpha(ContrastGuard.bestOnColor(tokens.accentBlue), alpha);
            }
            if (ACCENT_TEXT_KEYS.contains(keyName)) {
                // Keep white tab labels/indicators intact on Classic colored Light ActionBars
                if (!isDark
                        && ("actionBarTabActiveText".equals(keyName) || "actionBarTabLine".equals(keyName))
                        && ContrastGuard.relativeLuminance(originalColor) > 0.82) {
                    return null;
                }
                int safeText = ContrastGuard.ensureContrast(
                        tokens.accentText, sp.primarySurface, ContrastGuard.MIN_TEXT_CONTRAST);
                return preserveAlpha(safeText, alpha);
            }
            if (ACCENT_WASH_KEYS.contains(keyName)) {
                int washAlpha = alpha < 255 ? alpha : (isDark ? 48 : 34);
                return ContrastGuard.withAlpha(tokens.accentBlue, washAlpha);
            }
        }

        return null;
    }

    /**
     * Pure-Java AMOLED-only surface override helper (for Pure Black dark themes and unit tests).
     */
    public static Integer resolveAmoledOnlyOverride(String keyName, int originalColor) {
        if (keyName == null || keyName.isEmpty()) return null;
        if (keyName.startsWith("chat_inBubble") || keyName.startsWith("chat_outBubble")
                || keyName.contains("Text") || keyName.contains("Icon")
                || keyName.contains("Submenu") || keyName.contains("Popup")) {
            return null;
        }
        int alpha = (originalColor >>> 24) & 0xFF;
        if (alpha == 0) return null;
        return resolveAmoledSurface(keyName, alpha, false);
    }

    private static Integer resolveAmoledSurface(String keyName, int alpha, boolean preserveAccents) {
        if (PRIMARY_SURFACE_KEYS.contains(keyName)
                || AMOLED_EXTRA_PURE_BLACK_KEYS.contains(keyName)
                || "windowBackgroundGray".equals(keyName)
                || "windowBackgroundUnchecked".equals(keyName)
                || "chat_emojiSearchBackground".equals(keyName)
                || "chats_actionBackground".equals(keyName)
                || "profile_actionBackground".equals(keyName)
                || "windowBackgroundWhiteGrayLine".equals(keyName)
                || "featuredStickers_addButtonPressed".equals(keyName)) {
            // In combined mode (applyThemeToTelegram + accents), let accent keys keep their accent color!
            if (preserveAccents && ("chats_actionBackground".equals(keyName)
                    || "profile_actionBackground".equals(keyName)
                    || "featuredStickers_addButtonPressed".equals(keyName))) {
                return null;
            }
            return preserveAlpha(COLOR_PURE_BLACK, alpha);
        }
        if (ELEVATED_SURFACE_KEYS.contains(keyName)
                || "graySection".equals(keyName)
                || "chats_pinnedOverlay".equals(keyName)
                || "actionBarActionModeDefault".equals(keyName)
                || "actionBarActionModeDefaultTop".equals(keyName)
                || "chat_topPanelBackground".equals(keyName)
                || "chat_replyPanelLine".equals(keyName)) {
            if (preserveAccents && "chat_replyPanelLine".equals(keyName)) {
                return null;
            }
            return preserveAlpha(COLOR_AMOLED_ELEVATED, alpha);
        }
        if (DIVIDER_KEYS.contains(keyName)) {
            return preserveAlpha(COLOR_AMOLED_DIVIDER, alpha);
        }
        return null;
    }

    private static Integer resolveBubbleColor(
            String keyName,
            int originalColor,
            int alpha,
            ColorTokens tokens,
            SurfacePalette sp,
            boolean isDark,
            boolean amoledActive) {
        if ("chat_inBubble".equals(keyName)) {
            int inBg = isDark
                    ? (amoledActive ? 0xFF151820 : sp.elevatedSurface)
                    : sp.elevatedSurface;
            return preserveAlpha(inBg, alpha);
        }
        if ("chat_inBubbleSelected".equals(keyName)) {
            int inBg = isDark
                    ? (amoledActive ? 0xFF151820 : sp.elevatedSurface)
                    : sp.elevatedSurface;
            return preserveAlpha(ContrastGuard.blend(inBg, tokens.accentBlue, isDark ? 0.22f : 0.12f), alpha);
        }

        boolean isOutBubble = "chat_outBubble".equals(keyName)
                || "chat_outBubbleSelected".equals(keyName)
                || "chat_outBubbleGradient".equals(keyName)
                || "chat_outBubbleGradient1".equals(keyName)
                || "chat_outBubbleGradient2".equals(keyName)
                || "chat_outBubbleGradient3".equals(keyName)
                || "chat_outBubbleGradientAnimated".equals(keyName);
        if (isOutBubble) {
            boolean pastelLight = !isDark && ContrastGuard.relativeLuminance(originalColor) > 0.45;
            int g1;
            int g2;
            int g3;
            if (pastelLight) {
                g1 = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.20f);
                g2 = ContrastGuard.blend(0xFFFFFFFF, tokens.accentSecondary, 0.25f);
                g3 = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.28f);
            } else if (!isDark) {
                g1 = ContrastGuard.ensureContrast(tokens.accentBlue, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                g2 = ContrastGuard.ensureContrast(
                        ContrastGuard.blend(tokens.accentBlue, tokens.accentSecondary, 0.55f),
                        0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                g3 = ContrastGuard.ensureContrast(tokens.accentSecondary, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
            } else {
                float mix = tokens.material == SurfaceMaterial.NEON_AURORA ? 0.52f : 0.40f;
                g1 = ContrastGuard.ensureContrast(
                        ContrastGuard.blend(0xFF121622, tokens.accentBlue, mix), 0xFFFFFFFF, 5.2);
                g2 = ContrastGuard.ensureContrast(
                        ContrastGuard.blend(0xFF141826, tokens.accentSecondary, mix + 0.08f), 0xFFFFFFFF, 5.2);
                g3 = ContrastGuard.ensureContrast(
                        ContrastGuard.blend(0xFF161A2A, tokens.accentBlue, mix + 0.12f), 0xFFFFFFFF, 5.2);
            }
            if ("chat_outBubble".equals(keyName)
                    || "chat_outBubbleGradient".equals(keyName)
                    || "chat_outBubbleGradient1".equals(keyName)) {
                return preserveAlpha(g1, alpha);
            }
            if ("chat_outBubbleGradient2".equals(keyName) || "chat_outBubbleGradientAnimated".equals(keyName)) {
                return preserveAlpha(g2, alpha);
            }
            if ("chat_outBubbleGradient3".equals(keyName)) {
                return preserveAlpha(g3, alpha);
            }
            // Selected state
            int sel = pastelLight
                    ? ContrastGuard.blend(g2, tokens.accentBlue, 0.16f)
                    : ContrastGuard.blend(g1, isDark ? 0xFFFFFFFF : 0xFF000000, 0.14f);
            return preserveAlpha(sel, alpha);
        }

        if (OUT_BUBBLE_ACCENT_KEYS.contains(keyName)) {
            if (!isDark && ContrastGuard.relativeLuminance(originalColor) < 0.55) {
                int outSample = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.16f);
                int safeAcc = ContrastGuard.ensureContrast(tokens.accentText, outSample, ContrastGuard.MIN_TEXT_CONTRAST);
                return preserveAlpha(safeAcc, alpha);
            }
            int softLight = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.20f);
            return preserveAlpha(softLight, alpha);
        }
        return null;
    }

    /**
     * Generates a standards-compliant native Telegram {@code .attheme} document representing the
     * active 3-Axis theme so users can export &amp; share themes directly inside Telegram chats.
     */
    public static String buildAtThemeContent(
            String themeName, ColorTokens tokens, DesignConfig.State cfg, boolean isDark) {
        StringBuilder sb = new StringBuilder();
        sb.append("# TeleVip Next Native Theme Export\n");
        if (themeName != null && !themeName.trim().isEmpty()) {
            sb.append("# Name: ").append(themeName.trim()).append('\n');
        }
        sb.append("# Mode: ").append(isDark ? "Dark" : "Light")
                .append(" | Material: ").append(tokens != null ? tokens.material.slug : "clean").append('\n');

        DesignConfig.State effective = cfg != null ? cfg.copy() : new DesignConfig.State();
        effective.applyThemeToTelegram = true;
        effective.telegramThemeAccents = true;
        effective.telegramThemeSurfaces = true;
        effective.telegramThemeBubbles = true;

        int sampleSurface = isDark ? 0xFF181D25 : 0xFFFFFFFF;
        int sampleOutBubble = isDark ? 0xFF2B5278 : 0xFFE3F5D4;
        Map<String, Integer> out = new LinkedHashMap<>();

        for (String k : PRIMARY_SURFACE_KEYS) putResolved(out, k, sampleSurface, tokens, effective, isDark);
        for (String k : SECONDARY_SURFACE_KEYS) putResolved(out, k, sampleSurface, tokens, effective, isDark);
        for (String k : ELEVATED_SURFACE_KEYS) putResolved(out, k, sampleSurface, tokens, effective, isDark);
        for (String k : DIVIDER_KEYS) putResolved(out, k, isDark ? 0xFF242B36 : 0xFFE2E6EE, tokens, effective, isDark);
        for (String k : WHITE_GLYPH_ACCENT_FILL_KEYS) putResolved(out, k, 0xFF007AFF, tokens, effective, isDark);
        for (String k : WHITE_GLYPH_ACCENT_PRESSED_KEYS) putResolved(out, k, 0xFF0062CC, tokens, effective, isDark);
        for (String k : ACCENT_FILL_KEYS) putResolved(out, k, 0xFF007AFF, tokens, effective, isDark);
        for (String k : ACCENT_PRESSED_FILL_KEYS) putResolved(out, k, 0xFF0062CC, tokens, effective, isDark);
        for (String k : ACCENT_ON_FILL_KEYS) putResolved(out, k, 0xFFFFFFFF, tokens, effective, isDark);
        for (String k : ACCENT_TEXT_KEYS) putResolved(out, k, 0xFF007AFF, tokens, effective, isDark);
        for (String k : ACCENT_WASH_KEYS) putResolved(out, k, 0x33007AFF, tokens, effective, isDark);

        String[] bubbleKeys = {
                "chat_inBubble", "chat_inBubbleSelected",
                "chat_outBubble", "chat_outBubbleSelected",
                "chat_outBubbleGradient", "chat_outBubbleGradient2",
                "chat_outBubbleGradient3", "chat_outBubbleGradientAnimated"
        };
        for (String k : bubbleKeys) {
            int orig = k.startsWith("chat_in") ? sampleSurface : sampleOutBubble;
            putResolved(out, k, orig, tokens, effective, isDark);
        }
        for (String k : OUT_BUBBLE_ACCENT_KEYS) {
            putResolved(out, k, isDark ? 0xFF93C5FD : 0xFF3E9542, tokens, effective, isDark);
        }

        int[] wp = ChatWallpaperEngine.resolveGradientColors(tokens, isDark, effective.amoledBlackTelegram && isDark);
        out.put("chat_wallpaper", wp[0]);
        out.put("chat_wallpaper_gradient_to", wp[1]);
        out.put("chat_wallpaper_gradient_to2", wp[2]);
        out.put("chat_wallpaper_gradient_to3", wp[3]);
        out.put("chat_wallpaper_gradient_rotation", 45);

        for (Map.Entry<String, Integer> e : out.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        return sb.toString();
    }

    private static void putResolved(
            Map<String, Integer> dest,
            String key,
            int sampleOrig,
            ColorTokens tokens,
            DesignConfig.State cfg,
            boolean isDark) {
        Integer resolved = resolveColorOverride(key, sampleOrig, tokens, cfg, isDark);
        if (resolved != null) {
            dest.put(key, resolved);
        }
    }

    // --- Runtime Hook Wiring & Live Theme Refresh ---

    public static void init() {
        if (initialized) return;
        synchronized (TelegramThemeEngine.class) {
            if (initialized) return;
            initialized = true;
        }
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return;

            lastThemeSignature = buildThemeSignature(DesignConfig.getState());
            installThemeHooks(themeCls);
            ChatWallpaperEngine.init();

            DesignConfig.addListener(() -> {
                DesignConfig.State st = DesignConfig.getState();
                String sig = buildThemeSignature(st);
                if (!sig.equals(lastThemeSignature)) {
                    lastThemeSignature = sig;
                    scheduleLiveRefresh(themeCls);
                }
            });

            // Apply immediately on cold boot if theme or custom chat wallpaper is already enabled
            DesignConfig.State initial = DesignConfig.getState();
            if (isAnyTelegramThemeActive(initial, !Theme.isLight())
                    || ChatWallpaperEngine.isCustomWallpaperModeActive(initial)) {
                scheduleLiveRefresh(themeCls);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void installThemeHooks(final Class<?> themeCls) {
        // Primary (19/19 APKs): hook Theme.applyCommonTheme() in BEFORE so currentColors is already
        // populated by Telegram and our overrides flow cleanly into ALL Paints, Drawables & Bubbles!
        String commonName = Obfuscate.getMethodName("Theme", "applyCommonTheme");
        Method commonM = ReflectHelper.findMethodExactIfExists(themeCls, commonName);
        if (commonM == null && !"applyCommonTheme".equals(commonName)) {
            commonM = ReflectHelper.findMethodExactIfExists(themeCls, "applyCommonTheme");
        }
        if (commonM != null && Modifier.isStatic(commonM.getModifiers())) {
            HMethod.hookMethod(commonM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    applyOverridesToCurrentColors(themeCls);
                }
            });
            hookedApplyCommon = true;
        }

        // Secondary safety net: if applyCommonTheme wasn't mapped, hook applyTheme / applyThemeAnimated
        if (!hookedApplyCommon) {
            String applyName = Obfuscate.getMethodName("Theme", "applyTheme");
            String applyAnimName = Obfuscate.getMethodName("Theme", "applyThemeAnimated");
            for (Method m : themeCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())) continue;
                String n = m.getName();
                if (n.equals(applyName) || n.equals(applyAnimName)
                        || "applyTheme".equals(n) || "applyThemeAnimated".equals(n)) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            applyOverridesToCurrentColors(themeCls);
                        }
                    });
                }
            }
        }

        // Telegram 13.4+ Light-mode Day-theme short-circuit fix:
        // In Telegram's Theme.getColorFromTable(SparseIntArray colors, int key, boolean[] isDefault)
        // (R8: rbb.x0), when currentTheme == defaultTheme (built-in Light Day theme), Telegram
        // short-circuits directly to static defaultColors[] WITHOUT reading currentColors!
        // Hooking getColorFromTable in BEFORE (when colors == currentColors) ensures Light Mode
        // honors activeOverrideMap cleanly while leaving per-chat theme tables untouched.
        hookedGetColorFromTable = hookGetColorFromTable(themeCls);
        if (!hookedGetColorFromTable) {
            // Older/fork bases without getColorFromTable (e.g. Nicegram / NagramX / Beta):
            // hook Theme.getColor(int, boolean[], boolean) / ([Z, int, boolean) directly.
            hookGetColorCore(themeCls);
        }

        // Telegram 13.4+ New UI / Liquid Glass shadow override (Theme.y0(int, ResourcesProvider)->Integer):
        // Intercepts ~80 core UI keys BEFORE currentColors is consulted; hook AFTER so our overrides win!
        String overrideName = Obfuscate.getMethodName("Theme", "overrideColor");
        if (overrideName != null && !overrideName.isEmpty()) {
            for (Method m : themeCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) || !overrideName.equals(m.getName())) continue;
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length == 2 && pts[0] == int.class && m.getReturnType() == Integer.class) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void afterMethod(MethodHookParam param) {
                            Object res = param.getResult();
                            if (!(res instanceof Integer)) return;
                            SparseIntArray map = activeOverrideMap;
                            if (map == null) return;
                            int keyId = (Integer) param.args[0];
                            int idx = map.indexOfKey(keyId);
                            if (idx < 0) return;
                            int orig = (Integer) res;
                            int origAlpha = (orig >>> 24) & 0xFF;
                            if (origAlpha == 0) return;
                            int target = map.valueAt(idx);
                            Object rp = param.args[1];
                            if (rp != null) {
                                Boolean rpDark = Theme.isResourcesProviderDark(rp);
                                if (shouldSkipResourcesProviderOverride(orig, target, activeOverrideIsDark, rpDark)) {
                                    return;
                                }
                            }
                            param.setResult(preserveAlpha(target, origAlpha));
                        }
                    });
                    break;
                }
            }
        }
    }

    private static boolean hookGetColorFromTable(final Class<?> themeCls) {
        String mapped = Obfuscate.getMethodName("Theme", "getColorFromTable");
        Method target = null;
        if (mapped != null && !mapped.isEmpty()) {
            target = ReflectHelper.findMethodExactIfExists(
                    themeCls, mapped, SparseIntArray.class, int.class, boolean[].class);
        }
        if (target == null) {
            target = ReflectHelper.findMethodExactIfExists(
                    themeCls, "getColorFromTable", SparseIntArray.class, int.class, boolean[].class);
        }
        if (target == null) {
            for (Method m : themeCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != int.class) continue;
                if (m.isSynthetic() || m.getName().contains("$")) continue;
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length == 3 && pts[0] == SparseIntArray.class
                        && pts[1] == int.class && pts[2] == boolean[].class) {
                    target = m;
                    break;
                }
            }
        }
        if (target == null || !Modifier.isStatic(target.getModifiers()) || target.getReturnType() != int.class) {
            return false;
        }
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                SparseIntArray map = activeOverrideMap;
                if (map == null) return;
                Object tableArg = param.args[0];
                if (!(tableArg instanceof SparseIntArray)) return;
                SparseIntArray cur = cachedCurrentColorsRef;
                if (cur == null || tableArg != cur) {
                    SparseIntArray live = resolveCurrentColorsArray(themeCls);
                    cachedCurrentColorsRef = live;
                    if (live == null || tableArg != live) return;
                }
                int keyId = (Integer) param.args[1];
                int idx = map.indexOfKey(keyId);
                if (idx < 0) return;
                Object isDef = param.args[2];
                if (isDef instanceof boolean[]) {
                    boolean[] arr = (boolean[]) isDef;
                    if (arr.length > 0) arr[0] = false;
                }
                param.setResult(map.valueAt(idx));
            }
        });
        return true;
    }

    private static void hookGetColorCore(final Class<?> themeCls) {
        String mapped = Obfuscate.getMethodName("Theme", "getColorCore");
        Method target = null;
        if (mapped != null && !mapped.isEmpty()) {
            target = ReflectHelper.findMethodExactIfExists(
                    themeCls, mapped, boolean[].class, int.class, boolean.class);
            if (target == null) {
                target = ReflectHelper.findMethodExactIfExists(
                        themeCls, mapped, int.class, boolean[].class, boolean.class);
            }
        }
        if (target == null) {
            target = ReflectHelper.findMethodExactIfExists(
                    themeCls, "getColor", int.class, boolean[].class, boolean.class);
        }
        if (target == null) {
            for (Method m : themeCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != int.class) continue;
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length == 3 && pts[2] == boolean.class
                        && ((pts[0] == int.class && pts[1] == boolean[].class)
                        || (pts[0] == boolean[].class && pts[1] == int.class))) {
                    target = m;
                    break;
                }
            }
        }
        if (target == null || !Modifier.isStatic(target.getModifiers()) || target.getReturnType() != int.class) {
            return;
        }
        Class<?>[] pts = target.getParameterTypes();
        final int keyArgIdx = pts[0] == int.class ? 0 : 1;
        final int defArgIdx = keyArgIdx == 0 ? 1 : 0;
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                SparseIntArray map = activeOverrideMap;
                if (map == null) return;
                int keyId = (Integer) param.args[keyArgIdx];
                int idx = map.indexOfKey(keyId);
                if (idx < 0) return;
                Object isDef = param.args[defArgIdx];
                if (isDef instanceof boolean[]) {
                    boolean[] arr = (boolean[]) isDef;
                    if (arr.length > 0) arr[0] = false;
                }
                param.setResult(map.valueAt(idx));
            }
        });
    }

    /**
     * Pure-Java guard deciding whether a {@code Theme.overrideColor(key, resourcesProvider)}
     * override must be skipped to protect forced-dark or forced-light overlay surfaces AND text
     * (e.g. {@code PhotoViewer} / {@code Stories} dark overlays in Light mode, or per-chat Light
     * themes in Dark mode).
     */
    public static boolean shouldSkipResourcesProviderOverride(
            int origColor,
            int targetColor,
            boolean activeIsDark,
            Boolean providerIsDark) {
        if (providerIsDark != null && providerIsDark.booleanValue() != activeIsDark) {
            return true;
        }
        double origLum = ContrastGuard.relativeLuminance(origColor);
        double targetLum = ContrastGuard.relativeLuminance(targetColor);
        if (!activeIsDark) {
            // Protect dark overlay surfaces (dark -> bright) AND light-on-dark accent/text (bright -> dark)
            if (origLum < 0.22 && targetLum > 0.55) return true;
            if (origLum > 0.40 && targetLum < 0.28) return true;
        } else {
            // Protect light overlay surfaces (bright -> dark) AND dark-on-light accent/text (dark -> bright)
            if (origLum > 0.70 && targetLum < 0.25) return true;
            if (origLum < 0.28 && targetLum > 0.50) return true;
        }
        return false;
    }

    /**
     * Resolves the card background color for {@code TeleVipNextSettingsBannerView} so it adapts
     * seamlessly to Pure AMOLED Black ({@code #000000}), active TeleVip Material surfaces, or
     * Telegram's live native Settings card surface.
     */
    public static int resolveSettingsBannerSurfaceColor(
            DesignConfig.State cfg, ColorTokens tokens, boolean light) {
        if (!light && cfg != null && cfg.amoledBlackTelegram) {
            return COLOR_PURE_BLACK;
        }
        if (cfg != null && cfg.applyThemeToTelegram && cfg.telegramThemeSurfaces && tokens != null) {
            return computeSurfacePalette(tokens, !light, false).primarySurface;
        }
        int fallback = light ? 0xFFFFFFFF : 0xFF1C242F;
        return getLiveTelegramColorByKeyName("windowBackgroundWhite", fallback);
    }

    private static int getLiveTelegramColorByKeyName(String keyName, int fallback) {
        if (keyName == null || Utils.classLoader == null) return fallback;
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return fallback;
            getOrBuildKeyMap(themeCls);
            Map<String, Integer> nameToId = cachedNameToId;
            Integer keyObj = nameToId != null ? nameToId.get(keyName) : null;
            if (keyObj == null) return fallback;
            int keyId = keyObj;
            int color = Theme.getColor(keyId, 0);
            if (((color >>> 24) & 0xFF) == 0xFF) {
                return color;
            }
            SparseIntArray cur = resolveCurrentColorsArray(themeCls);
            if (cur != null) {
                int idx = cur.indexOfKey(keyId);
                if (idx >= 0) {
                    int val = cur.valueAt(idx);
                    if (((val >>> 24) & 0xFF) == 0xFF) {
                        return val;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    private static Handler getMainHandler() {
        Handler h = mainHandler;
        if (h == null) {
            synchronized (TelegramThemeEngine.class) {
                h = mainHandler;
                if (h == null) {
                    h = new Handler(Looper.getMainLooper());
                    mainHandler = h;
                }
            }
        }
        return h;
    }

    private static void scheduleLiveRefresh(final Class<?> themeCls) {
        final Handler handler = getMainHandler();
        handler.post(() -> {
            if (pendingRefreshRunnable != null) {
                handler.removeCallbacks(pendingRefreshRunnable);
            }
            pendingRefreshRunnable = () -> {
                pendingRefreshRunnable = null;
                if (Boolean.TRUE.equals(IN_REFRESH.get())) return;
                IN_REFRESH.set(Boolean.TRUE);
                try {
                    ChatWallpaperEngine.invalidateCache();
                    if (!Theme.refreshCurrentThemeColors()) {
                        applyOverridesToCurrentColors(themeCls);
                        Theme.reloadWallpaper();
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                } finally {
                    IN_REFRESH.remove();
                }
            };
            handler.postDelayed(pendingRefreshRunnable, 40L);
        });
    }

    private static void applyOverridesToCurrentColors(Class<?> themeCls) {
        try {
            DesignConfig.State st = DesignConfig.getState();
            boolean isDark = !Theme.isLight();
            Boolean prevDark = lastObservedDark;
            lastObservedDark = isDark;
            if (prevDark != null && prevDark.booleanValue() != isDark) {
                ChatWallpaperEngine.invalidateCache();
                TelegramAtmosphereHook.onNativeThemeChanged();
            }

            SparseIntArray curColors = resolveCurrentColorsArray(themeCls);
            if (curColors != null) {
                cachedCurrentColorsRef = curColors;
                restorePristineColors(curColors);
            }

            if (!isAnyTelegramThemeActive(st, isDark)) {
                activeOverrideMap = null;
                activeOverrideIsDark = isDark;
                return;
            }

            Map<Integer, String> idToName = getOrBuildKeyMap(themeCls);
            if (idToName.isEmpty() || curColors == null) return;

            ColorTokens tokens = st.applyThemeToTelegram ? PaletteEngine.resolve(!isDark) : null;
            boolean amoledActive = st.amoledBlackTelegram && isDark;
            boolean themeActive = st.applyThemeToTelegram && tokens != null;
            SurfacePalette sp = themeActive ? computeSurfacePalette(tokens, isDark, amoledActive) : null;
            SparseIntArray newMap = new SparseIntArray(idToName.size());
            SparseIntArray backupVals = new SparseIntArray(idToName.size());
            Set<Integer> inserted = new HashSet<>();

            for (Map.Entry<Integer, String> entry : idToName.entrySet()) {
                int keyId = entry.getKey();
                String keyName = entry.getValue();
                int idx = curColors.indexOfKey(keyId);
                boolean hadExisting = idx >= 0;
                int orig;
                if (hadExisting) {
                    orig = curColors.valueAt(idx);
                } else if (!isDark) {
                    // Built-in Light Day theme stores most keys in static defaultColors[] rather than currentColors.
                    orig = Theme.getDefaultColor(keyId, 0);
                    if (orig == 0 && !isOptionalGradientKey(keyName)) {
                        orig = fallbackBaselineColor(keyName, false);
                    }
                } else {
                    // In Dark mode, Theme.getDefaultColor reads static Day defaults; use dark baselines for missing keys.
                    orig = isOptionalGradientKey(keyName) ? 0 : fallbackBaselineColor(keyName, true);
                }
                Integer target = resolveColorOverrideWithSurface(keyName, orig, tokens, st, isDark, sp);
                if (target != null) {
                    if (hadExisting) {
                        backupVals.put(keyId, orig);
                    } else {
                        inserted.add(keyId);
                    }
                    curColors.put(keyId, target);
                    newMap.put(keyId, target);
                }
            }
            synchronized (PRISTINE_LOCK) {
                pristineColorsTarget = curColors;
                pristineOriginalValues = backupVals;
                pristineInsertedKeys = inserted;
            }
            activeOverrideIsDark = isDark;
            activeOverrideMap = newMap;
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void restorePristineColors(SparseIntArray curColors) {
        if (curColors == null) return;
        synchronized (PRISTINE_LOCK) {
            if (pristineColorsTarget != curColors) {
                pristineColorsTarget = null;
                pristineOriginalValues = null;
                pristineInsertedKeys = null;
                return;
            }
            if (pristineOriginalValues != null) {
                for (int i = 0; i < pristineOriginalValues.size(); i++) {
                    curColors.put(pristineOriginalValues.keyAt(i), pristineOriginalValues.valueAt(i));
                }
            }
            if (pristineInsertedKeys != null) {
                for (Integer keyId : pristineInsertedKeys) {
                    curColors.delete(keyId);
                }
            }
            pristineColorsTarget = null;
            pristineOriginalValues = null;
            pristineInsertedKeys = null;
        }
    }

    private static boolean isOptionalGradientKey(String keyName) {
        return "chat_outBubbleGradient".equals(keyName)
                || "chat_outBubbleGradient1".equals(keyName)
                || "chat_outBubbleGradient2".equals(keyName)
                || "chat_outBubbleGradient3".equals(keyName)
                || "chat_outBubbleGradientAnimated".equals(keyName);
    }

    private static int fallbackBaselineColor(String keyName, boolean isDark) {
        if (ACCENT_WASH_KEYS.contains(keyName)) {
            return isDark ? 0x3360A5FA : 0x26007AFF;
        }
        if (ACCENT_ON_FILL_KEYS.contains(keyName)) {
            return 0xFFFFFFFF;
        }
        if (WHITE_GLYPH_ACCENT_FILL_KEYS.contains(keyName)
                || WHITE_GLYPH_ACCENT_PRESSED_KEYS.contains(keyName)
                || ACCENT_FILL_KEYS.contains(keyName)
                || ACCENT_PRESSED_FILL_KEYS.contains(keyName)
                || ACCENT_TEXT_KEYS.contains(keyName)) {
            return 0xFF3390EC;
        }
        if ("chat_outBubble".equals(keyName) || "chat_outBubbleSelected".equals(keyName)) {
            return isDark ? 0xFF2B5278 : 0xFFE3F5D4;
        }
        return isDark ? 0xFF181D25 : 0xFFFFFFFF;
    }

    private static SparseIntArray resolveCurrentColorsArray(Class<?> themeCls) {
        try {
            Field f = cachedCurrentColorsField;
            if (f == null && !currentColorsFieldLookupDone) {
                String mapped = Obfuscate.getFieldName("Theme", "currentColors");
                if (mapped != null) {
                    f = ReflectHelper.findFieldIfExists(themeCls, mapped);
                }
                if (f == null) {
                    f = ReflectHelper.findFieldIfExists(themeCls, "currentColors");
                }
                if (f != null && Modifier.isStatic(f.getModifiers())
                        && SparseIntArray.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    cachedCurrentColorsField = f;
                } else {
                    f = null;
                }
            }
            if (f != null) {
                Object val = f.get(null);
                if (val instanceof SparseIntArray) {
                    currentColorsFieldLookupDone = true;
                    return (SparseIntArray) val;
                }
            }
            if (currentColorsFieldLookupDone) {
                return null;
            }
            // Fallback: pick largest SparseIntArray whose entries actually hold opaque ARGB colors
            Field bestField = null;
            SparseIntArray best = null;
            for (Field cand : themeCls.getDeclaredFields()) {
                if (!Modifier.isStatic(cand.getModifiers())
                        || !SparseIntArray.class.isAssignableFrom(cand.getType())) continue;
                cand.setAccessible(true);
                Object v = cand.get(null);
                if (!(v instanceof SparseIntArray)) continue;
                SparseIntArray arr = (SparseIntArray) v;
                if (arr.size() < 40) continue;
                // Skip fallbackKeys (values are small key IDs with alpha == 0)
                if (((arr.valueAt(0) >>> 24) & 0xFF) == 0 && ((arr.valueAt(arr.size() / 2) >>> 24) & 0xFF) == 0) {
                    continue;
                }
                if (best == null || arr.size() > best.size()) {
                    best = arr;
                    bestField = cand;
                }
            }
            if (bestField != null) {
                cachedCurrentColorsField = bestField;
            }
            currentColorsFieldLookupDone = true;
            return best;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, String> getOrBuildKeyMap(Class<?> themeCls) {
        Map<Integer, String> cached = cachedIdToName;
        if (cached != null) return cached;

        Map<Integer, String> built = new HashMap<>();
        try {
            // Path 1: Unobfuscated static int key_<name> fields on Theme
            for (Field f : themeCls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
                String fn = f.getName();
                if (!fn.startsWith("key_")) continue;
                String keyName = fn.substring(4);
                if (isRelevantKey(keyName)) {
                    f.setAccessible(true);
                    built.put(f.getInt(null), keyName);
                }
            }

            // Path 2: R8-safe lookup via ThemeColors SparseArray<String> / Map<String, Integer>
            if (built.isEmpty()) {
                Class<?> keyMapperCls = ClassLoad.getClass(ClassNames.THEME_KEY_MAPPER, Utils.classLoader, false);
                if (keyMapperCls != null) {
                    for (Method m : keyMapperCls.getDeclaredMethods()) {
                        if (Modifier.isStatic(m.getModifiers()) && m.getParameterCount() == 0
                                && SparseArray.class.isAssignableFrom(m.getReturnType())) {
                            m.setAccessible(true);
                            Object res = m.invoke(null);
                            if (res instanceof SparseArray) {
                                SparseArray<?> sa = (SparseArray<?>) res;
                                for (int i = 0; i < sa.size(); i++) {
                                    Object v = sa.valueAt(i);
                                    if (v instanceof String && isRelevantKey((String) v)) {
                                        built.put(sa.keyAt(i), (String) v);
                                    }
                                }
                            }
                            if (!built.isEmpty()) break;
                        }
                    }
                    if (built.isEmpty()) {
                        for (Field f : keyMapperCls.getDeclaredFields()) {
                            if (Modifier.isStatic(f.getModifiers()) && Map.class.isAssignableFrom(f.getType())) {
                                f.setAccessible(true);
                                Object mapObj = f.get(null);
                                if (mapObj instanceof Map) {
                                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) mapObj).entrySet()) {
                                        if (entry.getKey() instanceof String
                                                && entry.getValue() instanceof Integer
                                                && isRelevantKey((String) entry.getKey())) {
                                            built.put((Integer) entry.getValue(), (String) entry.getKey());
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }

        if (!built.isEmpty()) {
            Map<String, Integer> reverse = new HashMap<>(built.size());
            for (Map.Entry<Integer, String> e : built.entrySet()) {
                reverse.putIfAbsent(e.getValue(), e.getKey());
            }
            cachedNameToId = reverse;
            cachedIdToName = built;
        }
        return built;
    }

    private static boolean isRelevantKey(String k) {
        return PRIMARY_SURFACE_KEYS.contains(k)
                || SECONDARY_SURFACE_KEYS.contains(k)
                || ELEVATED_SURFACE_KEYS.contains(k)
                || DIVIDER_KEYS.contains(k)
                || AMOLED_EXTRA_PURE_BLACK_KEYS.contains(k)
                || WHITE_GLYPH_ACCENT_FILL_KEYS.contains(k)
                || WHITE_GLYPH_ACCENT_PRESSED_KEYS.contains(k)
                || ACCENT_FILL_KEYS.contains(k)
                || ACCENT_PRESSED_FILL_KEYS.contains(k)
                || ACCENT_ON_FILL_KEYS.contains(k)
                || ACCENT_TEXT_KEYS.contains(k)
                || ACCENT_WASH_KEYS.contains(k)
                || OUT_BUBBLE_ACCENT_KEYS.contains(k)
                || "chat_inBubble".equals(k)
                || "chat_inBubbleSelected".equals(k)
                || "chat_outBubble".equals(k)
                || "chat_outBubbleSelected".equals(k)
                || "chat_outBubbleGradient".equals(k)
                || "chat_outBubbleGradient1".equals(k)
                || "chat_outBubbleGradient2".equals(k)
                || "chat_outBubbleGradient3".equals(k)
                || "chat_outBubbleGradientAnimated".equals(k);
    }

    private static String buildThemeSignature(DesignConfig.State st) {
        if (st == null) return "";
        CustomThemeSpec ct = st.getActiveCustomTheme();
        String ctSig = ct != null
                ? (ct.id + ":" + ct.material + ":" + ct.accentLight + ":" + ct.accentDark + ":" + ct.secondaryLight + ":" + ct.secondaryDark)
                : "";
        return st.amoledBlackTelegram + "|" + st.applyThemeToTelegram
                + "|" + st.telegramThemeAccents + "|" + st.telegramThemeSurfaces + "|" + st.telegramThemeBubbles
                + "|" + st.telegramChatWallpaperMode + "|" + st.telegramChatWallpaperImageVer
                + "|" + st.material + "|" + st.paletteSource + "|" + st.palettePreset
                + "|" + st.atmosphereMode + "|" + st.atmospherePackId
                + "|" + ctSig;
    }

    private static SurfacePalette computeSurfacePalette(ColorTokens t, boolean isDark, boolean amoled) {
        if (amoled && isDark) {
            return new SurfacePalette(COLOR_PURE_BLACK, COLOR_PURE_BLACK, COLOR_AMOLED_ELEVATED, COLOR_AMOLED_DIVIDER);
        }
        SurfaceMaterial m = t.material;
        int glow1 = t.glowPrimary != 0 ? t.glowPrimary : t.accentBlue;
        boolean customPalette = t.paletteSource != PaletteSource.TELEGRAM;
        if (!isDark) {
            switch (m) {
                case MATERIAL_YOU: {
                    int primary = ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.085f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFFEEF1F7, t.accentBlue, 0.16f),
                            ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.04f),
                            ContrastGuard.blend(primary, t.accentBlue, 0.16f));
                }
                case LIQUID_GLASS: {
                    int primary = ContrastGuard.blend(0xFFF6FAFF, glow1, 0.11f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFFE7F0FC, t.accentBlue, 0.15f),
                            ContrastGuard.blend(0xFFFFFFFF, glow1, 0.03f),
                            ContrastGuard.blend(primary, t.accentBlue, 0.14f));
                }
                case NEON_AURORA: {
                    int primary = ContrastGuard.blend(0xFFF9F4FF, t.accentBlue, 0.12f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFFEEE5FF, t.accentSecondary, 0.20f),
                            ContrastGuard.blend(0xFFFFFFFF, t.accentSecondary, 0.055f),
                            ContrastGuard.blend(primary, t.accentSecondary, 0.19f));
                }
                case CLEAN:
                default: {
                    if (customPalette) {
                        int primary = ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.035f);
                        return new SurfacePalette(
                                primary,
                                ContrastGuard.blend(0xFFF1F3F7, t.accentBlue, 0.075f),
                                0xFFFFFFFF,
                                ContrastGuard.blend(primary, t.accentBlue, 0.12f));
                    }
                    return new SurfacePalette(0xFFFFFFFF, 0xFFF2F4F8, 0xFFFFFFFF, 0xFFE3E6ED);
                }
            }
        }
        switch (m) {
            case MATERIAL_YOU: {
                int primary = ContrastGuard.blend(0xFF141822, t.accentBlue, 0.13f);
                return new SurfacePalette(
                        primary,
                        ContrastGuard.blend(0xFF0C0F17, t.accentBlue, 0.09f),
                        ContrastGuard.blend(0xFF1D2332, t.accentBlue, 0.17f),
                        ContrastGuard.blend(primary, t.accentBlue, 0.22f));
            }
            case LIQUID_GLASS: {
                int primary = ContrastGuard.blend(0xFF0E1727, t.accentBlue, 0.14f);
                return new SurfacePalette(
                        primary,
                        ContrastGuard.blend(0xFF080E1A, t.accentBlue, 0.10f),
                        ContrastGuard.blend(0xFF15233A, t.accentBlue, 0.18f),
                        ContrastGuard.blend(primary, t.accentBlue, 0.20f));
            }
            case NEON_AURORA: {
                int primary = ContrastGuard.blend(0xFF120C28, t.accentBlue, 0.17f);
                return new SurfacePalette(
                        primary,
                        ContrastGuard.blend(0xFF090619, t.accentSecondary, 0.14f),
                        ContrastGuard.blend(0xFF1C143D, t.accentSecondary, 0.22f),
                        ContrastGuard.blend(primary, t.accentSecondary, 0.26f));
            }
            case CLEAN:
            default: {
                if (customPalette) {
                    int primary = ContrastGuard.blend(0xFF171C24, t.accentBlue, 0.05f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFF0F1319, t.accentBlue, 0.04f),
                            ContrastGuard.blend(0xFF202632, t.accentBlue, 0.07f),
                            ContrastGuard.blend(primary, t.accentBlue, 0.14f));
                }
                return new SurfacePalette(0xFF181D25, 0xFF11151B, 0xFF202631, 0xFF282E3A);
            }
        }
    }

    private static int preserveAlpha(int rgbColor, int originalAlpha) {
        if (originalAlpha >= 255) {
            return (0xFF << 24) | (rgbColor & 0x00FFFFFF);
        }
        return ((originalAlpha & 0xFF) << 24) | (rgbColor & 0x00FFFFFF);
    }

    private static Set<String> unmodifiableSet(String... keys) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(keys)));
    }

    private static final class SurfacePalette {
        final int primarySurface;
        final int secondarySurface;
        final int elevatedSurface;
        final int dividerColor;

        SurfacePalette(int primarySurface, int secondarySurface, int elevatedSurface, int dividerColor) {
            this.primarySurface = primarySurface;
            this.secondarySurface = secondarySurface;
            this.elevatedSurface = elevatedSurface;
            this.dividerColor = dividerColor;
        }
    }
}
