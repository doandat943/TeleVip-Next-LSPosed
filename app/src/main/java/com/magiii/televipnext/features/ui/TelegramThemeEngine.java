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
            "chats_tabUnreadUnactiveBackground",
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
            "profile_actionBackground",
            "featuredStickers_addButton",
            "featuredStickers_addButton2",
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
            "chat_recordedVoiceBackground",
            "chat_messagePanelVoiceBackground",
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

    static final Set<String> ACCENT_PRESSED_FILL_KEYS = unmodifiableSet(
            "chats_actionPressedBackground",
            "profile_actionPressedBackground",
            "featuredStickers_addButtonPressed",
            "location_actionPressedBackground",
            "chat_recordedVoiceDarkerBackground",
            "chat_messagePanelVoicePressed",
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
            "chat_selectedBackground",
            "glass_tabSelected"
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
    private static volatile Map<Integer, String> cachedIdToName;
    private static volatile Field cachedCurrentColorsField;
    private static volatile SparseIntArray activeOverrideMap;
    private static volatile boolean activeOverrideIsDark = false;
    private static volatile String lastThemeSignature = "";
    private static Runnable pendingRefreshRunnable;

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

        SurfacePalette sp = computeSurfacePalette(tokens, isDark, amoledActive);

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
            if (ACCENT_FILL_KEYS.contains(keyName)) {
                return preserveAlpha(tokens.accentBlue, alpha);
            }
            if (ACCENT_PRESSED_FILL_KEYS.contains(keyName)) {
                int pressed = ContrastGuard.blend(tokens.accentBlue, isDark ? 0xFFFFFFFF : 0xFF000000, 0.14f);
                return preserveAlpha(pressed, alpha);
            }
            if (ACCENT_ON_FILL_KEYS.contains(keyName)) {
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
     * Backward-compatible pure-Java AMOLED-only helper (used by {@link AmoledThemeHook} and unit tests).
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
                            if (param.args[1] != null) {
                                // Protect per-overlay forced dark/light surfaces (e.g. PhotoViewer dark overlay in light mode)
                                boolean origDark = ContrastGuard.relativeLuminance(orig) < 0.22;
                                boolean targetLight = ContrastGuard.relativeLuminance(target) > 0.65;
                                if (!activeOverrideIsDark && origDark && targetLight) return;
                                boolean origLight = ContrastGuard.relativeLuminance(orig) > 0.72;
                                boolean targetDark = ContrastGuard.relativeLuminance(target) < 0.20;
                                if (activeOverrideIsDark && origLight && targetDark) return;
                            }
                            param.setResult(preserveAlpha(target, origAlpha));
                        }
                    });
                    break;
                }
            }
        }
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
            if (!isAnyTelegramThemeActive(st, isDark)) {
                activeOverrideMap = null;
                activeOverrideIsDark = isDark;
                return;
            }

            Map<Integer, String> idToName = getOrBuildKeyMap(themeCls);
            if (idToName.isEmpty()) return;

            SparseIntArray curColors = resolveCurrentColorsArray(themeCls);
            if (curColors == null) return;

            ColorTokens tokens = st.applyThemeToTelegram ? PaletteEngine.resolve(!isDark) : null;
            SparseIntArray newMap = new SparseIntArray(idToName.size());

            for (Map.Entry<Integer, String> entry : idToName.entrySet()) {
                int keyId = entry.getKey();
                String keyName = entry.getValue();
                int idx = curColors.indexOfKey(keyId);
                int orig;
                if (idx >= 0) {
                    orig = curColors.valueAt(idx);
                } else {
                    // Telegram built-in Day/Night themes store most keys in defaultColors rather than
                    // currentColors; read the true default baseline so every surface, tab, and bubble updates!
                    orig = Theme.getDefaultColor(keyId, 0);
                    if (orig == 0 && !isOptionalGradientKey(keyName)) {
                        orig = fallbackBaselineColor(keyName, isDark);
                    }
                }
                Integer target = resolveColorOverride(keyName, orig, tokens, st, isDark);
                if (target != null) {
                    curColors.put(keyId, target);
                    newMap.put(keyId, target);
                }
            }
            activeOverrideIsDark = isDark;
            activeOverrideMap = newMap;
        } catch (Throwable t) {
            Logger.e(t);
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
        if (ACCENT_FILL_KEYS.contains(keyName) || ACCENT_PRESSED_FILL_KEYS.contains(keyName)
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
            if (f == null) {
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
                    return (SparseIntArray) val;
                }
            }
            // Fallback: pick largest SparseIntArray whose entries actually hold opaque ARGB colors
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
                }
            }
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
