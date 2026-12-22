package com.magiii.televipnext.features.ui.theming;

import android.util.SparseArray;
import android.util.SparseIntArray;
import android.view.View;
import android.view.ViewParent;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.AccentColor;
import com.magiii.televipnext.design.tokens.ColorTokens;
import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.design.tokens.PaletteEngine;
import com.magiii.televipnext.xposed.HMethod;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperConfig;
import com.magiii.televipnext.features.ui.wallpaper.ChatWallpaperEngine;
/**
 * Unified live Theme &amp; Surface Engine projecting TeleVip Next's active Design Studio style
 * ({@link SurfaceMaterial}, optional Atmosphere accent tint, and Pure AMOLED Black) directly onto
 * Telegram's native {@code Theme} color table ({@code Theme.currentColors}) with zero per-frame
 * overhead, WCAG contrast guards, instant live updates via {@link Theme#refreshCurrentThemeColors()},
 * and 100% clean revert.
 */
public final class TelegramThemeEngine {

    public static final int COLOR_PURE_BLACK = 0xFF000000;
    public static final int COLOR_AMOLED_ELEVATED = 0xFF0B0B0B;
    public static final int COLOR_AMOLED_DIVIDER = 0xFF161616;

    // --- 1. Surface Key Groups (verified against Telegram 13.4+ ThemeColors) ---

    private static final Set<String> GLASS_SURFACE_KEYS = unmodifiableSet(
            "glass_targetMainTabs",
            "glass_targetMainTopPanel"
    );

    private static final Set<String> PRIMARY_SURFACE_KEYS = unmodifiableSet(
            "windowBackgroundWhite",
            "actionBarDefault",
            "actionBarDefaultArchived",
            "chat_messagePanelBackground",
            "chat_emojiPanelBackground",
            "chats_menuBackground",
            "player_background",
            "inappPlayerBackground",
            "navigationBarColor",
            "glass_targetMainTabs",
            "glass_targetMainTopPanel"
    );

    private static final Set<String> ACTION_BAR_KEYS = unmodifiableSet(
            "actionBarDefault",
            "actionBarDefaultArchived"
    );

    private static final Set<String> SECONDARY_SURFACE_KEYS = unmodifiableSet(
            "windowBackgroundGray",
            "dialogBackgroundGray",
            "chat_emojiSearchBackground",
            "dialogSearchBackground",
            "graySection",
            "actionBarActionModeDefault",
            "actionBarActionModeDefaultTop",
            "chat_topPanelBackground"
    );

    private static final Set<String> ELEVATED_SURFACE_KEYS = unmodifiableSet(
            "dialogBackground"
    );

    private static final Set<String> DIVIDER_KEYS = unmodifiableSet(
            "divider",
            "windowBackgroundGrayShadow",
            "windowBackgroundWhiteGrayLine",
            "chat_messagePanelShadow",
            "chat_emojiPanelShadowLine"
    );

    // --- 2. Accent & Control Key Groups ---

    private static final Set<String> ACCENT_FILL_KEYS = unmodifiableSet(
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
    private static final Set<String> WHITE_GLYPH_ACCENT_FILL_KEYS = unmodifiableSet(
            "profile_actionBackground",
            "featuredStickers_addButton",
            "featuredStickers_addButton2",
            "chat_messagePanelVoiceBackground",
            "chat_recordedVoiceBackground"
    );

    private static final Set<String> WHITE_GLYPH_ACCENT_PRESSED_KEYS = unmodifiableSet(
            "profile_actionPressedBackground",
            "featuredStickers_addButtonPressed",
            "chat_messagePanelVoicePressed",
            "chat_recordedVoiceDarkerBackground"
    );

    private static final Set<String> ACCENT_PRESSED_FILL_KEYS = unmodifiableSet(
            "chats_actionPressedBackground",
            "location_actionPressedBackground",
            "chat_inFileBackgroundSelected",
            "chat_inLoaderSelected"
    );

    private static final Set<String> ACCENT_ON_FILL_KEYS = unmodifiableSet(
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

    private static final Set<String> ACCENT_TEXT_KEYS = unmodifiableSet(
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

    private static final Set<String> ACCENT_WASH_KEYS = unmodifiableSet(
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

    private static final Set<String> OUT_BUBBLE_ACCENT_KEYS = unmodifiableSet(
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
            "chat_outViaBotNameText",
            "chat_outForwardedNameText",
            "chat_outSiteNameText"
    );

    private static final Set<String> OPTIONAL_GRADIENT_KEYS = unmodifiableSet(
            "chat_outBubbleGradient",
            "chat_outBubbleGradient1",
            "chat_outBubbleGradient2",
            "chat_outBubbleGradient3",
            "chat_outBubbleGradientAnimated"
    );

    private static final Set<String> BUBBLE_COLOR_KEY_SET = unmodifiableSet(
            "chat_inBubble",
            "chat_inBubbleSelected",
            "chat_outBubble",
            "chat_outBubbleSelected",
            "chat_outBubbleGradient",
            "chat_outBubbleGradient1",
            "chat_outBubbleGradient2",
            "chat_outBubbleGradient3",
            "chat_outBubbleGradientAnimated"
    );

    private static volatile boolean initialized = false;
    private static volatile boolean applyCommonHookInstalled = false;
    private static volatile boolean hotColorHooksInstalled = false;
    private static volatile Class<?> resolvedThemeCls;
    private static volatile Map<Integer, String> cachedIdToName;
    private static volatile Map<String, Integer> cachedNameToId;
    private static volatile Field cachedCurrentColorsField;
    private static volatile boolean currentColorsFieldLookupDone;
    private static volatile SparseIntArray cachedCurrentColorsRef;
    private static volatile ActiveThemeSnapshot activeSnapshot;
    private static volatile Boolean lastObservedDark = null;
    private static volatile String lastColorThemeSignature = "";
    private static volatile String lastWallpaperSignature = "";
    private static Runnable pendingRefreshRunnable;

    private static final Object PRISTINE_LOCK = new Object();
    private static SparseIntArray pristineColorsTarget;
    private static SparseIntArray pristineOriginalValues;
    private static SparseIntArray pristineAppliedValues;
    private static Set<Integer> pristineInsertedKeys;

    private static final ThreadLocal<IdentityHashMap<View, Boolean>> DETACHED_WALK_VISITED = new ThreadLocal<>();
    private static final ThreadLocal<Integer> DETACHED_WALK_DEPTH = new ThreadLocal<>();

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
            Integer amoled = resolveAmoledSurface(keyName, alpha);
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
                return ContrastGuard.withAlpha(target, alpha);
            }
            if (PRIMARY_SURFACE_KEYS.contains(keyName)) {
                return ContrastGuard.withAlpha(sp.primarySurface, alpha);
            }
            if (SECONDARY_SURFACE_KEYS.contains(keyName)) {
                return ContrastGuard.withAlpha(sp.secondarySurface, alpha);
            }
            if (ELEVATED_SURFACE_KEYS.contains(keyName)) {
                return ContrastGuard.withAlpha(sp.elevatedSurface, alpha);
            }
            if (DIVIDER_KEYS.contains(keyName)) {
                return ContrastGuard.withAlpha(sp.dividerColor, alpha);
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
                return ContrastGuard.withAlpha(safeWhiteFill, alpha);
            }
            if (WHITE_GLYPH_ACCENT_PRESSED_KEYS.contains(keyName)) {
                int safeWhiteFill = ContrastGuard.ensureContrast(
                        tokens.accentBlue, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                int pressed = ContrastGuard.ensureContrast(
                        ContrastGuard.blend(safeWhiteFill, 0xFF000000, 0.14f),
                        0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                return ContrastGuard.withAlpha(pressed, alpha);
            }
            if (ACCENT_FILL_KEYS.contains(keyName)) {
                return ContrastGuard.withAlpha(tokens.accentBlue, alpha);
            }
            if (ACCENT_PRESSED_FILL_KEYS.contains(keyName)) {
                int pressed = ContrastGuard.blend(tokens.accentBlue, isDark ? 0xFFFFFFFF : 0xFF000000, 0.14f);
                return ContrastGuard.withAlpha(pressed, alpha);
            }
            if (ACCENT_ON_FILL_KEYS.contains(keyName)) {
                if ("profile_actionIcon".equals(keyName)) {
                    return ContrastGuard.withAlpha(0xFFFFFFFF, alpha);
                }
                return ContrastGuard.withAlpha(ContrastGuard.bestOnColor(tokens.accentBlue), alpha);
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
                return ContrastGuard.withAlpha(safeText, alpha);
            }
            if (ACCENT_WASH_KEYS.contains(keyName)) {
                int washAlpha = alpha < 255 ? alpha : (isDark ? 48 : 34);
                return ContrastGuard.withAlpha(tokens.accentBlue, washAlpha);
            }
        }

        return null;
    }

    private static Integer resolveAmoledSurface(String keyName, int alpha) {
        if (ELEVATED_SURFACE_KEYS.contains(keyName)
                || "graySection".equals(keyName)
                || "actionBarActionModeDefault".equals(keyName)
                || "actionBarActionModeDefaultTop".equals(keyName)
                || "chat_topPanelBackground".equals(keyName)) {
            return ContrastGuard.withAlpha(COLOR_AMOLED_ELEVATED, alpha);
        }
        if (PRIMARY_SURFACE_KEYS.contains(keyName)
                || SECONDARY_SURFACE_KEYS.contains(keyName)) {
            return ContrastGuard.withAlpha(COLOR_PURE_BLACK, alpha);
        }
        if (DIVIDER_KEYS.contains(keyName)) {
            return ContrastGuard.withAlpha(COLOR_AMOLED_DIVIDER, alpha);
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
            return ContrastGuard.withAlpha(inBg, alpha);
        }
        if ("chat_inBubbleSelected".equals(keyName)) {
            int inBg = isDark
                    ? (amoledActive ? 0xFF151820 : sp.elevatedSurface)
                    : sp.elevatedSurface;
            return ContrastGuard.withAlpha(ContrastGuard.blend(inBg, tokens.accentBlue, isDark ? 0.22f : 0.12f), alpha);
        }

        if (BUBBLE_COLOR_KEY_SET.contains(keyName)) {
            boolean pastelLight = !isDark && ContrastGuard.relativeLuminance(originalColor) > 0.45;
            int g1;
            int g2;
            int g3;
            if (pastelLight) {
                g1 = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.14f);
                g2 = ContrastGuard.blend(0xFFFFFFFF, tokens.accentSecondary, 0.17f);
                g3 = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.20f);
            } else if (!isDark) {
                g1 = ContrastGuard.ensureContrast(tokens.accentBlue, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                g2 = ContrastGuard.ensureContrast(
                        ContrastGuard.blend(tokens.accentBlue, tokens.accentSecondary, 0.55f),
                        0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
                g3 = ContrastGuard.ensureContrast(tokens.accentSecondary, 0xFFFFFFFF, ContrastGuard.MIN_TEXT_CONTRAST);
            } else {
                float mix = 0.40f;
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
                return ContrastGuard.withAlpha(g1, alpha);
            }
            if ("chat_outBubbleGradient2".equals(keyName) || "chat_outBubbleGradientAnimated".equals(keyName)) {
                return ContrastGuard.withAlpha(g2, alpha);
            }
            if ("chat_outBubbleGradient3".equals(keyName)) {
                return ContrastGuard.withAlpha(g3, alpha);
            }
            // Selected state
            int sel = pastelLight
                    ? ContrastGuard.blend(g2, tokens.accentBlue, 0.14f)
                    : ContrastGuard.blend(g1, isDark ? 0xFFFFFFFF : 0xFF000000, 0.14f);
            return ContrastGuard.withAlpha(sel, alpha);
        }

        if (OUT_BUBBLE_ACCENT_KEYS.contains(keyName)) {
            if (!isDark && ContrastGuard.relativeLuminance(originalColor) < 0.55) {
                int outSample = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.14f);
                int safeAcc = ContrastGuard.ensureContrast(tokens.accentText, outSample, ContrastGuard.MIN_TEXT_CONTRAST);
                return ContrastGuard.withAlpha(safeAcc, alpha);
            }
            int softLight = ContrastGuard.blend(0xFFFFFFFF, tokens.accentBlue, 0.20f);
            return ContrastGuard.withAlpha(softLight, alpha);
        }
        return null;
    }

    // --- Runtime Hook Wiring & Live Theme Refresh ---

    private static boolean isAnyThemeConfigEnabled(DesignConfig.State st) {
        if (st == null) return false;
        if (st.amoledBlackTelegram) return true;
        return st.applyThemeToTelegram
                && (st.telegramThemeAccents || st.telegramThemeSurfaces || st.telegramThemeBubbles);
    }

    private static boolean needsApplyCommonHook(DesignConfig.State st) {
        return isAnyThemeConfigEnabled(st)
                || ChatWallpaperEngine.isAnyWallpaperOverrideConfigured(st)
                || (st != null && st.applyAtmosphereToTelegram);
    }

    public static void init() {
        if (initialized) return;
        synchronized (TelegramThemeEngine.class) {
            if (initialized) return;
            initialized = true;
        }
        try {
            Class<?> themeCls = ClassLoad.getClass(ClassNames.THEME, Utils.classLoader, false);
            if (themeCls == null) return;
            resolvedThemeCls = themeCls;

            DesignConfig.State initial = DesignConfig.getState();
            lastColorThemeSignature = buildColorThemeSignature(initial);
            lastWallpaperSignature = buildChatWallpaperSignature(initial);
            ensureHooksForState(themeCls, initial);

            DesignConfig.addListener(() -> {
                DesignConfig.State st = DesignConfig.getState();
                ensureHooksForState(themeCls, st);
                String colorSig = buildColorThemeSignature(st);
                String wpSig = buildChatWallpaperSignature(st);
                boolean colorChanged = !colorSig.equals(lastColorThemeSignature);
                boolean wpChanged = !wpSig.equals(lastWallpaperSignature);
                lastColorThemeSignature = colorSig;
                lastWallpaperSignature = wpSig;
                if (colorChanged || wpChanged) {
                    scheduleLiveRefresh(themeCls, colorChanged);
                }
            });

            // Apply immediately on cold boot if theme or custom chat wallpaper is already enabled
            boolean themeActive = isAnyTelegramThemeActive(initial, !Theme.isLight());
            boolean wpActive = ChatWallpaperEngine.isWallpaperOverrideActive(initial);
            if (themeActive || wpActive) {
                scheduleLiveRefresh(themeCls, themeActive);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void refreshLive() {
        Class<?> themeCls = resolvedThemeCls;
        if (!initialized || themeCls == null) return;
        ensureHooksForState(themeCls, DesignConfig.getState());
        scheduleLiveRefresh(themeCls, true);
    }

    private static void ensureHooksForState(final Class<?> themeCls, DesignConfig.State st) {
        if (themeCls == null) return;
        boolean needCommon = needsApplyCommonHook(st) && !applyCommonHookInstalled;
        boolean needHotColors = isAnyThemeConfigEnabled(st) && !hotColorHooksInstalled;
        if (!needCommon && !needHotColors) return;
        synchronized (TelegramThemeEngine.class) {
            if (needsApplyCommonHook(st) && !applyCommonHookInstalled) {
                applyCommonHookInstalled = true;
                Method commonM = MappedReflect.resolveStaticMethod(themeCls, "Theme", "applyCommonTheme");
                if (commonM != null) {
                    HMethod.hookMethod(commonM, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            applyOverridesToCurrentColors(themeCls);
                        }
                    });
                }
            }
            if (isAnyThemeConfigEnabled(st) && !hotColorHooksInstalled) {
                hotColorHooksInstalled = true;
                installHotColorHooks(themeCls);
            }
        }
    }

    private static void installHotColorHooks(final Class<?> themeCls) {

        // Telegram 13.4+ Light-mode Day-theme short-circuit fix:
        // In Telegram's Theme.getColorFromTable(SparseIntArray colors, int key, boolean[] isDefault)
        // (R8: rbb.x0), when currentTheme == defaultTheme (built-in Light Day theme), Telegram
        // short-circuits directly to static defaultColors[] WITHOUT reading currentColors!
        // Hooking getColorFromTable in BEFORE (when colors == currentColors) ensures Light Mode
        // honors activeOverrideMap cleanly while leaving per-chat theme tables untouched.
        if (!hookGetColorFromTable(themeCls)) {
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
                            ActiveThemeSnapshot snap = activeSnapshot;
                            if (snap == null) return;
                            int orig = (Integer) res;
                            int origAlpha = (orig >>> 24) & 0xFF;
                            if (origAlpha == 0) return;
                            int keyId = (Integer) param.args[0];
                            Map<Integer, String> idToName = cachedIdToName;
                            String keyName = idToName != null ? idToName.get(keyId) : null;
                            int target;
                            if (keyName != null && isOrigDependentOverrideKey(keyName)) {
                                Integer dynamicTarget = resolveColorOverrideWithSurface(
                                        keyName, orig, snap.tokens, snap.state, snap.isDark, snap.sp);
                                if (dynamicTarget == null) return;
                                target = dynamicTarget;
                            } else {
                                int idx = snap.overrideMap.indexOfKey(keyId);
                                if (idx < 0) return;
                                target = snap.overrideMap.valueAt(idx);
                            }
                            Object rp = param.args[1];
                            if (rp != null) {
                                Boolean rpDark = Theme.isResourcesProviderDark(rp);
                                if (shouldSkipResourcesProviderOverride(orig, target, snap.isDark, rpDark)) {
                                    return;
                                }
                            }
                            param.setResult(ContrastGuard.withAlpha(target, origAlpha));
                        }
                    });
                    break;
                }
            }
        }

        installDetachedThemeBindHooks();
    }

    /**
     * Telegram 13.2+ binds fragment backgrounds and view colors through {@code ThemeBind} and only
     * refreshes attached window roots on {@code didSetNewTheme}. Buried fragments in
     * {@code ActionBarLayout} and inactive tabs in {@code MainTabsActivity} ({@code ViewPagerFixed})
     * are detached from the window while settings are open, so their {@code ThemeBind}-bound
     * backgrounds (such as {@code DialogsActivity$ContentView}) stay stuck on the previous theme
     * color until restart. Walk detached fragment views with Telegram's native {@code ThemeBind}
     * walker right before {@code onThemeColorsChanged()} runs.
     */
    private static void installDetachedThemeBindHooks() {
        Class<?> themeBindCls = ClassLoad.getClass(ClassNames.THEME_BIND, Utils.classLoader, false);
        if (themeBindCls == null) return;
        Method obtainWalkerM = MappedReflect.probeStaticMethod(
                themeBindCls, "ThemeBind", "obtainWalker", boolean.class, int.class, HashSet.class);
        if (obtainWalkerM == null) return;
        Class<?> walkerCls = obtainWalkerM.getReturnType();
        Method walkM = MappedReflect.probeInstanceMethod(walkerCls, "ThemeBindWalker", "walk", View.class);
        Method endM = MappedReflect.probeInstanceMethod(walkerCls, "ThemeBindWalker", "end");
        if (walkM == null || endM == null) return;

        Class<?> bfCls = ClassLoad.getClass(ClassNames.BASE_FRAGMENT, Utils.classLoader, false);
        if (bfCls == null) return;
        final Method getFragViewM = MappedReflect.probeInstanceMethod(bfCls, "BaseFragment", "getFragmentView");
        final Field fragViewF = MappedReflect.resolveField(bfCls, "BaseFragment", "fragmentView");
        final Field actionBarF = MappedReflect.resolveField(bfCls, "BaseFragment", "actionBar");
        if (getFragViewM == null && fragViewF == null) return;

        final DetachedThemeBindBridge bridge = new DetachedThemeBindBridge(
                obtainWalkerM, walkM, endM, getFragViewM, fragViewF, actionBarF);

        Class<?> ablCls = ClassLoad.getClass(ClassNames.ACTION_BAR_LAYOUT, Utils.classLoader, false);
        Method notifyThemeM = ablCls != null
                ? MappedReflect.probeInstanceMethod(ablCls, "ActionBarLayout", "notifyFragmentsThemeColorsChanged")
                : null;
        final Method getStackM = ablCls != null
                ? MappedReflect.probeInstanceMethod(ablCls, "ActionBarLayout", "getFragmentStack")
                : null;
        if (notifyThemeM != null && getStackM != null) {
            HMethod.hookMethod(notifyThemeM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    IdentityHashMap<View, Boolean> visited = beginDetachedWalkPass();
                    try {
                        Object stackObj = getStackM.invoke(param.thisObject);
                        if (stackObj instanceof List) {
                            bridge.refreshDetachedFragments((List<?>) stackObj, visited);
                        }
                    } catch (Throwable ignored) {}
                }

                @Override
                protected void afterMethod(MethodHookParam param) {
                    endDetachedWalkPass();
                }
            });
        }

        Method onThemeColorsChangedM = MappedReflect.probeInstanceMethod(
                bfCls, "BaseFragment", "onThemeColorsChanged");
        if (onThemeColorsChangedM != null) {
            HMethod.hookMethod(onThemeColorsChangedM, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.thisObject == null) return;
                    bridge.refreshDetachedFragment(param.thisObject, DETACHED_WALK_VISITED.get());
                }
            });
        }
    }

    static boolean shouldWalkDetachedRoot(
            boolean attachedToWindow,
            View view,
            IdentityHashMap<View, Boolean> visitedRoots) {
        return shouldWalkDetachedNode(
                attachedToWindow,
                view,
                v -> {
                    ViewParent parent = v.getParent();
                    return parent instanceof View ? (View) parent : null;
                },
                visitedRoots);
    }

    static <T> boolean shouldWalkDetachedNode(
            boolean attachedToWindow,
            T node,
            java.util.function.Function<T, T> parentLookup,
            IdentityHashMap<T, Boolean> visitedRoots) {
        if (node == null || attachedToWindow) {
            return false;
        }
        if (visitedRoots == null) {
            return true;
        }
        if (visitedRoots.containsKey(node)) {
            return false;
        }
        if (parentLookup != null) {
            T parent = parentLookup.apply(node);
            while (parent != null) {
                if (visitedRoots.containsKey(parent)) {
                    return false;
                }
                parent = parentLookup.apply(parent);
            }
        }
        return true;
    }

    private static IdentityHashMap<View, Boolean> beginDetachedWalkPass() {
        Integer cur = DETACHED_WALK_DEPTH.get();
        int next = cur != null ? cur + 1 : 1;
        DETACHED_WALK_DEPTH.set(next);
        IdentityHashMap<View, Boolean> visited = DETACHED_WALK_VISITED.get();
        if (visited == null) {
            visited = new IdentityHashMap<>();
            DETACHED_WALK_VISITED.set(visited);
        }
        return visited;
    }

    private static void endDetachedWalkPass() {
        Integer cur = DETACHED_WALK_DEPTH.get();
        int next = cur != null ? cur - 1 : 0;
        if (next <= 0) {
            DETACHED_WALK_DEPTH.remove();
            DETACHED_WALK_VISITED.remove();
        } else {
            DETACHED_WALK_DEPTH.set(next);
        }
    }

    private static final class DetachedThemeBindBridge {
        final Method obtainWalkerM;
        final Method walkM;
        final Method endM;
        final Method getFragViewM;
        final Field fragViewF;
        final Field actionBarF;

        DetachedThemeBindBridge(
                Method obtainWalkerM,
                Method walkM,
                Method endM,
                Method getFragViewM,
                Field fragViewF,
                Field actionBarF) {
            this.obtainWalkerM = obtainWalkerM;
            this.walkM = walkM;
            this.endM = endM;
            this.getFragViewM = getFragViewM;
            this.fragViewF = fragViewF;
            this.actionBarF = actionBarF;
        }

        void refreshDetachedFragments(List<?> fragments, IdentityHashMap<View, Boolean> visited) {
            if (fragments == null || fragments.isEmpty()) return;
            Object walker = null;
            try {
                for (int i = 0; i < fragments.size(); i++) {
                    Object frag = fragments.get(i);
                    if (frag == null) continue;
                    walker = walkIfDetached(resolveFragmentView(frag), visited, walker);
                    walker = walkIfDetached(resolveActionBarView(frag), visited, walker);
                }
            } catch (Throwable ignored) {
            } finally {
                finishWalker(walker);
            }
        }

        void refreshDetachedFragment(Object frag, IdentityHashMap<View, Boolean> visited) {
            Object walker = null;
            try {
                walker = walkIfDetached(resolveFragmentView(frag), visited, walker);
                walker = walkIfDetached(resolveActionBarView(frag), visited, walker);
            } catch (Throwable ignored) {
            } finally {
                finishWalker(walker);
            }
        }

        private Object walkIfDetached(
                View view, IdentityHashMap<View, Boolean> visited, Object walker) {
            if (view == null || !shouldWalkDetachedRoot(view.isAttachedToWindow(), view, visited)) {
                return walker;
            }
            try {
                if (walker == null) {
                    walker = obtainWalkerM.invoke(null, Boolean.TRUE, 0, null);
                    if (walker == null) return null;
                }
                walkM.invoke(walker, view);
                if (visited != null) {
                    visited.put(view, Boolean.TRUE);
                }
            } catch (Throwable ignored) {}
            return walker;
        }

        private void finishWalker(Object walker) {
            if (walker == null) return;
            try {
                endM.invoke(walker);
            } catch (Throwable ignored) {}
        }

        private View resolveFragmentView(Object frag) {
            try {
                if (getFragViewM != null) {
                    Object v = getFragViewM.invoke(frag);
                    if (v instanceof View) return (View) v;
                }
                if (fragViewF != null) {
                    Object v = fragViewF.get(frag);
                    if (v instanceof View) return (View) v;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private View resolveActionBarView(Object frag) {
            if (actionBarF == null) return null;
            try {
                Object v = actionBarF.get(frag);
                return v instanceof View ? (View) v : null;
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    private static boolean hookGetColorFromTable(final Class<?> themeCls) {
        Method target = MappedReflect.probeStaticMethod(
                themeCls, "Theme", "getColorFromTable", SparseIntArray.class, int.class, boolean[].class);
        if (target == null) {
            return false;
        }
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                Object tableArg = param.args[0];
                if (!(tableArg instanceof SparseIntArray)) return;
                SparseIntArray cur = cachedCurrentColorsRef;
                if (cur == null) {
                    cur = resolveCurrentColorsArray(themeCls);
                    cachedCurrentColorsRef = cur;
                }
                if (cur == null || tableArg != cur) return;
                applyActiveColorOverride(param, (Integer) param.args[1], param.args[2]);
            }
        });
        return true;
    }

    private static void hookGetColorCore(final Class<?> themeCls) {
        Method target = MappedReflect.probeStaticMethod(
                themeCls, "Theme", "getColorCore", int.class, boolean[].class, boolean.class);
        if (target == null) {
            target = MappedReflect.probeStaticMethod(
                    themeCls, null, "getColor", int.class, boolean[].class, boolean.class);
        }
        if (target == null) {
            return;
        }
        HMethod.hookMethod(target, new BaseMethodHook() {
            @Override
            protected void beforeMethod(MethodHookParam param) {
                applyActiveColorOverride(param, (Integer) param.args[0], param.args[1]);
            }
        });
    }

    private static boolean isOrigDependentOverrideKey(String keyName) {
        return ACTION_BAR_KEYS.contains(keyName)
                || GLASS_SURFACE_KEYS.contains(keyName)
                || BUBBLE_COLOR_KEY_SET.contains(keyName)
                || OUT_BUBBLE_ACCENT_KEYS.contains(keyName)
                || "actionBarTabActiveText".equals(keyName)
                || "actionBarTabLine".equals(keyName);
    }

    private static void applyActiveColorOverride(
            BaseMethodHook.MethodHookParam param, int keyId, Object isDefArg) {
        ActiveThemeSnapshot snap = activeSnapshot;
        if (snap == null) return;
        SparseIntArray map = snap.overrideMap;
        int idx = map.indexOfKey(keyId);
        if (idx < 0) return;
        if (isDefArg instanceof boolean[]) {
            boolean[] arr = (boolean[]) isDefArg;
            if (arr.length > 0) arr[0] = false;
        }
        param.setResult(map.valueAt(idx));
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
        if (providerIsDark != null) {
            return providerIsDark.booleanValue() != activeIsDark;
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

    public static int getLiveColor(String keyName, int fallback) {
        return getLiveTelegramColorByKeyName(keyName, fallback);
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

    private static void scheduleLiveRefresh(final Class<?> themeCls, final boolean refreshColors) {
        MainThread.post(() -> {
            if (pendingRefreshRunnable != null) {
                MainThread.removeCallbacks(pendingRefreshRunnable);
            }
            pendingRefreshRunnable = () -> {
                pendingRefreshRunnable = null;
                try {
                    ChatWallpaperEngine.invalidateCache();
                    if (refreshColors) {
                        DesignConfig.State curSt = DesignConfig.getState();
                        if (!isAnyTelegramThemeActive(curSt, !Theme.isLight())) {
                            activeSnapshot = null;
                            restorePristineColors();
                        }
                        if (!Theme.refreshCurrentThemeColors()) {
                            applyOverridesToCurrentColors(themeCls);
                            Theme.reloadWallpaper();
                        }
                    } else {
                        Theme.reloadWallpaper();
                    }
                } catch (Throwable t) {
                    Logger.e(t);
                }
            };
            MainThread.postDelayed(pendingRefreshRunnable, 40L);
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
                TelegramAtmosphereHook.refreshAll();
            }

            SparseIntArray curColors = resolveCurrentColorsArray(themeCls);
            if (curColors != null) {
                cachedCurrentColorsRef = curColors;
            }
            restorePristineColors();

            if (!isAnyTelegramThemeActive(st, isDark)) {
                activeSnapshot = null;
                return;
            }

            Map<Integer, String> idToName = getOrBuildKeyMap(themeCls);
            if (idToName.isEmpty() || curColors == null) {
                activeSnapshot = null;
                return;
            }

            ColorTokens tokens = st.applyThemeToTelegram ? PaletteEngine.resolve(!isDark) : null;
            boolean amoledActive = st.amoledBlackTelegram && isDark;
            boolean themeActive = st.applyThemeToTelegram && tokens != null;
            SurfacePalette sp = themeActive ? computeSurfacePalette(tokens, isDark, amoledActive) : null;
            SparseIntArray newMap = new SparseIntArray(idToName.size());
            SparseIntArray backupVals = new SparseIntArray(idToName.size());
            SparseIntArray appliedVals = new SparseIntArray(idToName.size());
            Set<Integer> inserted = new HashSet<>();

            for (Map.Entry<Integer, String> entry : idToName.entrySet()) {
                int keyId = entry.getKey();
                String keyName = entry.getValue();
                int idx = curColors.indexOfKey(keyId);
                boolean hadExisting = idx >= 0;
                int orig;
                if (hadExisting) {
                    orig = curColors.valueAt(idx);
                } else if (GLASS_SURFACE_KEYS.contains(keyName)) {
                    // Never synthesize opaque 0xFF glass surfaces into currentColors; overrideColor recolors them live with real alpha.
                    orig = 0;
                } else if (!isDark) {
                    // Built-in Light Day theme stores most keys in static defaultColors[] rather than currentColors.
                    orig = Theme.getDefaultColor(keyId, 0);
                    if (orig == 0 && !OPTIONAL_GRADIENT_KEYS.contains(keyName)) {
                        orig = fallbackBaselineColor(keyName, false);
                    }
                } else {
                    // In Dark mode, Theme.getDefaultColor reads static Day defaults; use dark baselines for missing keys.
                    orig = OPTIONAL_GRADIENT_KEYS.contains(keyName) ? 0 : fallbackBaselineColor(keyName, true);
                }
                Integer target = resolveColorOverrideWithSurface(keyName, orig, tokens, st, isDark, sp);
                if (target != null) {
                    if (hadExisting) {
                        backupVals.put(keyId, orig);
                    } else {
                        inserted.add(keyId);
                    }
                    appliedVals.put(keyId, target);
                    curColors.put(keyId, target);
                    newMap.put(keyId, target);
                }
            }
            synchronized (PRISTINE_LOCK) {
                pristineColorsTarget = curColors;
                pristineOriginalValues = backupVals;
                pristineAppliedValues = appliedVals;
                pristineInsertedKeys = inserted;
            }
            activeSnapshot = new ActiveThemeSnapshot(newMap, tokens, st, sp, isDark);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void restorePristineColors() {
        synchronized (PRISTINE_LOCK) {
            SparseIntArray target = pristineColorsTarget;
            if (target == null) return;
            if (pristineOriginalValues != null) {
                for (int i = 0; i < pristineOriginalValues.size(); i++) {
                    int keyId = pristineOriginalValues.keyAt(i);
                    int cIdx = target.indexOfKey(keyId);
                    int aIdx = pristineAppliedValues != null ? pristineAppliedValues.indexOfKey(keyId) : -1;
                    if (aIdx < 0 || (cIdx >= 0 && target.valueAt(cIdx) == pristineAppliedValues.valueAt(aIdx))) {
                        target.put(keyId, pristineOriginalValues.valueAt(i));
                    }
                }
            }
            if (pristineInsertedKeys != null) {
                for (Integer keyId : pristineInsertedKeys) {
                    int cIdx = target.indexOfKey(keyId);
                    int aIdx = pristineAppliedValues != null ? pristineAppliedValues.indexOfKey(keyId) : -1;
                    if (cIdx >= 0 && (aIdx < 0 || target.valueAt(cIdx) == pristineAppliedValues.valueAt(aIdx))) {
                        target.delete(keyId);
                    }
                }
            }
            pristineColorsTarget = null;
            pristineOriginalValues = null;
            pristineAppliedValues = null;
            pristineInsertedKeys = null;
        }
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
            if (!currentColorsFieldLookupDone) {
                Field f = MappedReflect.resolveField(themeCls, "Theme", "currentColors");
                if (f != null && Modifier.isStatic(f.getModifiers())
                        && SparseIntArray.class.isAssignableFrom(f.getType())) {
                    cachedCurrentColorsField = f;
                }
                currentColorsFieldLookupDone = true;
            }
            Field f = cachedCurrentColorsField;
            if (f == null) return null;
            Object val = f.get(null);
            return val instanceof SparseIntArray ? (SparseIntArray) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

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

            // Path 2: R8-safe lookup via AutoMapped ThemeColors#getColorKeyNames()
            if (built.isEmpty()) {
                Class<?> keyMapperCls = ClassLoad.getClass(ClassNames.THEME_KEY_MAPPER, Utils.classLoader, false);
                Method mapperM = keyMapperCls != null
                        ? MappedReflect.resolveStaticMethod(keyMapperCls, "ThemeColors", "getColorKeyNames")
                        : null;
                if (mapperM != null) {
                    Object res = mapperM.invoke(null);
                    if (res instanceof SparseArray) {
                        SparseArray<?> sa = (SparseArray<?>) res;
                        for (int i = 0; i < sa.size(); i++) {
                            Object v = sa.valueAt(i);
                            if (v instanceof String && isRelevantKey((String) v)) {
                                built.put(sa.keyAt(i), (String) v);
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
                || WHITE_GLYPH_ACCENT_FILL_KEYS.contains(k)
                || WHITE_GLYPH_ACCENT_PRESSED_KEYS.contains(k)
                || ACCENT_FILL_KEYS.contains(k)
                || ACCENT_PRESSED_FILL_KEYS.contains(k)
                || ACCENT_ON_FILL_KEYS.contains(k)
                || ACCENT_TEXT_KEYS.contains(k)
                || ACCENT_WASH_KEYS.contains(k)
                || OUT_BUBBLE_ACCENT_KEYS.contains(k)
                || BUBBLE_COLOR_KEY_SET.contains(k);
    }

    public static String buildAccentSignature(DesignConfig.State st) {
        if (AccentColor.ATMOSPHERE.slug.equals(st.accentColor)) {
            return st.accentColor + "|" + st.atmosphereMode + "|" + st.atmospherePackId;
        }
        return st.accentColor;
    }

    public static String buildPaletteAndMaterialSignature(DesignConfig.State st) {
        return st.material + "|" + DesignConfig.normalizeBackgroundTint(st.backgroundTint)
                + "|" + buildAccentSignature(st);
    }

    static String buildColorThemeSignature(DesignConfig.State st) {
        if (st == null) return "";
        boolean anyStyle = st.applyThemeToTelegram
                && (st.telegramThemeAccents || st.telegramThemeSurfaces || st.telegramThemeBubbles);
        if (!anyStyle && !st.amoledBlackTelegram) {
            return "off";
        }
        if (!anyStyle) {
            return "amoled";
        }
        return st.amoledBlackTelegram + "|" + st.telegramThemeAccents + "|" + st.telegramThemeSurfaces
                + "|" + st.telegramThemeBubbles + "|" + buildPaletteAndMaterialSignature(st);
    }

    static String buildChatWallpaperSignature(DesignConfig.State st) {
        if (st == null) return "";
        String wpMode = DesignConfig.normalizeWallpaperMode(st.telegramChatWallpaperMode);
        int blur = Math.max(0, Math.min(25, st.telegramChatWallpaperBlur));
        boolean hasPerChat = ChatWallpaperConfig.countOverrides() > 0;
        if (DesignConfig.WALLPAPER_MODE_TELEGRAM.equals(wpMode) && blur == 0 && !hasPerChat) {
            return DesignConfig.WALLPAPER_MODE_TELEGRAM;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(wpMode)
                .append('|').append(blur)
                .append('|').append(st.telegramChatWallpaperImageVer)
                .append('|').append(st.amoledBlackTelegram)
                .append('|').append(buildAccentSignature(st));
        if (DesignConfig.WALLPAPER_MODE_PATTERN.equals(wpMode) || hasPerChat) {
            sb.append('|').append(st.applyAtmosphereToTelegram)
                    .append('|').append(st.atmosphereMode)
                    .append('|').append(st.atmospherePackId);
        }
        return sb.toString();
    }

    private static SurfacePalette computeSurfacePalette(ColorTokens t, boolean isDark, boolean amoled) {
        if (amoled && isDark) {
            return new SurfacePalette(COLOR_PURE_BLACK, COLOR_PURE_BLACK, COLOR_AMOLED_ELEVATED, COLOR_AMOLED_DIVIDER);
        }
        SurfaceMaterial m = t.material;
        boolean tinted = t.backgroundTinted;
        if (!isDark) {
            switch (m) {
                case CLEAN_2: {
                    if (!tinted) {
                        return new SurfacePalette(0xFFFFFFFF, 0xFFEEF1F7, 0xFFFFFFFF, 0xFFE3E6ED);
                    }
                    int primary = ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.06f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFFEEF1F7, t.accentBlue, 0.09f),
                            ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.03f),
                            ContrastGuard.blend(primary, t.accentBlue, 0.11f));
                }
                case FROSTED_GLASS: {
                    if (!tinted) {
                        return new SurfacePalette(0xFFF6F8FB, 0xFFE7ECF3, 0xFFFFFFFF, 0xFFDCE2EC);
                    }
                    int primary = ContrastGuard.blend(0xFFF6FAFF, t.accentBlue, 0.09f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFFE7F0FC, t.accentBlue, 0.14f),
                            ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.03f),
                            ContrastGuard.blend(primary, t.accentBlue, 0.14f));
                }
                case NEO_BRUTAL:
                    return tinted
                            ? new SurfacePalette(
                                    0xFFFFFFFF,
                                    ContrastGuard.blend(0xFFF4F4F0, t.accentBlue, 0.06f),
                                    0xFFFFFFFF,
                                    0xFF2B303A)
                            : new SurfacePalette(0xFFFFFFFF, 0xFFF4F4F0, 0xFFFFFFFF, 0xFF2B303A);
                case EDITORIAL_PAPER:
                    return tinted
                            ? new SurfacePalette(
                                    ContrastGuard.blend(0xFFFAF6EE, t.accentBlue, 0.025f),
                                    ContrastGuard.blend(0xFFECE5D8, t.accentBlue, 0.05f),
                                    ContrastGuard.blend(0xFFFCF9F2, t.accentBlue, 0.02f),
                                    ContrastGuard.blend(0xFFD9CFC0, t.accentBlue, 0.06f))
                            : new SurfacePalette(0xFFFAF6EE, 0xFFECE5D8, 0xFFFCF9F2, 0xFFD9CFC0);
                case CYBER_HUD: {
                    if (!tinted) {
                        return new SurfacePalette(0xFFF4F6FA, 0xFFE2E6EE, 0xFFFAFCFF, 0xFFD1D8E3);
                    }
                    int primary = ContrastGuard.blend(0xFFF3F7FD, t.accentBlue, 0.06f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFFE2E9F4, t.accentBlue, 0.09f),
                            0xFFFAFCFF,
                            ContrastGuard.blend(primary, t.accentBlue, 0.18f));
                }
                case CLEAN:
                default: {
                    if (!tinted) {
                        return new SurfacePalette(0xFFFFFFFF, 0xFFF2F4F8, 0xFFFFFFFF, 0xFFE3E6ED);
                    }
                    int primary = ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.03f);
                    return new SurfacePalette(
                            primary,
                            ContrastGuard.blend(0xFFF2F4F8, t.accentBlue, 0.06f),
                            ContrastGuard.blend(0xFFFFFFFF, t.accentBlue, 0.015f),
                            ContrastGuard.blend(primary, t.accentBlue, 0.09f));
                }
            }
        }
        switch (m) {
            case CLEAN_2: {
                if (!tinted) {
                    return new SurfacePalette(0xFF141822, 0xFF0C0F17, 0xFF1D2332, 0xFF282E3A);
                }
                int primary = ContrastGuard.blend(0xFF141822, t.accentBlue, 0.13f);
                return new SurfacePalette(
                        primary,
                        ContrastGuard.blend(0xFF0C0F17, t.accentBlue, 0.09f),
                        ContrastGuard.blend(0xFF1D2332, t.accentBlue, 0.17f),
                        ContrastGuard.blend(primary, t.accentBlue, 0.22f));
            }
            case FROSTED_GLASS: {
                if (!tinted) {
                    return new SurfacePalette(0xFF11151C, 0xFF080D14, 0xFF1A202B, 0xFF2B3240);
                }
                int primary = ContrastGuard.blend(0xFF0E1524, t.accentBlue, 0.15f);
                return new SurfacePalette(
                        primary,
                        ContrastGuard.blend(0xFF080D18, t.accentBlue, 0.11f),
                        ContrastGuard.blend(0xFF152036, t.accentBlue, 0.19f),
                        ContrastGuard.blend(primary, t.accentBlue, 0.22f));
            }
            case NEO_BRUTAL:
                return tinted
                        ? new SurfacePalette(
                                0xFF15171D,
                                ContrastGuard.blend(0xFF0B0C10, t.accentBlue, 0.07f),
                                0xFF1F222B,
                                0xFF3A404E)
                        : new SurfacePalette(0xFF15171D, 0xFF0B0C10, 0xFF1F222B, 0xFF3A404E);
            case EDITORIAL_PAPER:
                return tinted
                        ? new SurfacePalette(
                                ContrastGuard.blend(0xFF1B1815, t.accentBlue, 0.04f),
                                ContrastGuard.blend(0xFF12100E, t.accentBlue, 0.06f),
                                ContrastGuard.blend(0xFF24201C, t.accentBlue, 0.04f),
                                ContrastGuard.blend(0xFF352F29, t.accentBlue, 0.08f))
                        : new SurfacePalette(0xFF1B1815, 0xFF12100E, 0xFF24201C, 0xFF352F29);
            case CYBER_HUD: {
                if (!tinted) {
                    return new SurfacePalette(0xFF0C1018, 0xFF05080F, 0xFF161C27, 0xFF2A3242);
                }
                int primary = ContrastGuard.blend(0xFF0A101B, t.accentBlue, 0.12f);
                return new SurfacePalette(
                        primary,
                        ContrastGuard.blend(0xFF05080F, t.accentBlue, 0.08f),
                        ContrastGuard.blend(0xFF121B2D, t.accentBlue, 0.16f),
                        ContrastGuard.blend(primary, t.accentBlue, 0.28f));
            }
            case CLEAN:
            default: {
                if (!tinted) {
                    return new SurfacePalette(0xFF171B22, 0xFF101319, 0xFF1F242E, 0xFF2A303C);
                }
                int primary = ContrastGuard.blend(0xFF171B22, t.accentBlue, 0.06f);
                return new SurfacePalette(
                        primary,
                        ContrastGuard.blend(0xFF101319, t.accentBlue, 0.08f),
                        ContrastGuard.blend(0xFF1F242E, t.accentBlue, 0.08f),
                        ContrastGuard.blend(primary, t.accentBlue, 0.14f));
            }
        }
    }

    private static Set<String> unmodifiableSet(String... keys) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(keys)));
    }

    private static final class ActiveThemeSnapshot {
        final SparseIntArray overrideMap;
        final ColorTokens tokens;
        final DesignConfig.State state;
        final SurfacePalette sp;
        final boolean isDark;

        ActiveThemeSnapshot(
                SparseIntArray overrideMap,
                ColorTokens tokens,
                DesignConfig.State state,
                SurfacePalette sp,
                boolean isDark) {
            this.overrideMap = overrideMap;
            this.tokens = tokens;
            this.state = state;
            this.sp = sp;
            this.isDark = isDark;
        }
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
