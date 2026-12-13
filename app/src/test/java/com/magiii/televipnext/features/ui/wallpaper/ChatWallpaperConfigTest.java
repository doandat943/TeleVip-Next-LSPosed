package com.magiii.televipnext.features.ui.wallpaper;

import com.magiii.televipnext.core.config.JsonConfigStore;
import com.magiii.televipnext.design.custom.DesignConfig;

import org.junit.After;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ChatWallpaperConfigTest {

    @After
    public void tearDown() {
        ChatWallpaperConfig.resetForTests();
    }

    @Test
    public void perChatOverrideCrudAndSerializationWork() {
        final Map<String, String> mem = new HashMap<>();
        ChatWallpaperConfig.setTestStorage(new JsonConfigStore.StorageAdapter() {
            @Override
            public String readJson() {
                return mem.get("data");
            }

            @Override
            public boolean writeJson(String json) {
                mem.put("data", json);
                return true;
            }
        });

        assertFalse(ChatWallpaperConfig.isOverrideGroupThemeWallpapers());
        assertEquals(0, ChatWallpaperConfig.countOverrides());
        assertNull(ChatWallpaperConfig.getOverride(0, -100123456L));

        ChatWallpaperConfig.setOverrideGroupThemeWallpapers(true);
        ChatWallpaperConfig.setOverride(0, -100123456L, DesignConfig.WALLPAPER_MODE_GRADIENT);
        ChatWallpaperConfig.setOverride(1, 987654L, DesignConfig.WALLPAPER_MODE_PATTERN);
        ChatWallpaperConfig.setImageOverride(0, 555L);

        assertTrue(ChatWallpaperConfig.isOverrideGroupThemeWallpapers());
        assertEquals(3, ChatWallpaperConfig.countOverrides());

        ChatWallpaperConfig.ChatOverride ov0 = ChatWallpaperConfig.getOverride(0, -100123456L);
        assertNotNull(ov0);
        assertEquals(DesignConfig.WALLPAPER_MODE_GRADIENT, ov0.mode);

        ChatWallpaperConfig.ChatOverride ovImg = ChatWallpaperConfig.getOverride(0, 555L);
        assertNotNull(ovImg);
        assertEquals(DesignConfig.WALLPAPER_MODE_IMAGE, ovImg.mode);
        assertTrue(ovImg.imageVersion > 0L);

        // Selecting telegram default clears that dialog's override
        ChatWallpaperConfig.setOverride(0, -100123456L, DesignConfig.WALLPAPER_MODE_TELEGRAM);
        assertNull(ChatWallpaperConfig.getOverride(0, -100123456L));
        assertEquals(2, ChatWallpaperConfig.countOverrides());

        // Round-trip through JSON
        String raw = ChatWallpaperConfig.toJson(ChatWallpaperConfig.getState());
        ChatWallpaperConfig.State parsed = ChatWallpaperConfig.parseFromJson(raw);
        assertTrue(parsed.overrideGroupThemeWallpapers);
        assertEquals(2, parsed.overrides.size());

        ChatWallpaperConfig.clearAllOverrides();
        assertEquals(0, ChatWallpaperConfig.countOverrides());
        assertTrue(ChatWallpaperConfig.isOverrideGroupThemeWallpapers());
    }

    @Test
    public void normalizeOverrideModeFiltersInvalidAndTelegramModes() {
        assertEquals(DesignConfig.WALLPAPER_MODE_GRADIENT,
                ChatWallpaperConfig.normalizeOverrideMode(DesignConfig.WALLPAPER_MODE_GRADIENT));
        assertEquals(DesignConfig.WALLPAPER_MODE_PATTERN,
                ChatWallpaperConfig.normalizeOverrideMode(DesignConfig.WALLPAPER_MODE_PATTERN));
        assertEquals(DesignConfig.WALLPAPER_MODE_IMAGE,
                ChatWallpaperConfig.normalizeOverrideMode(DesignConfig.WALLPAPER_MODE_IMAGE));
        assertNull(ChatWallpaperConfig.normalizeOverrideMode(DesignConfig.WALLPAPER_MODE_TELEGRAM));
        assertNull(ChatWallpaperConfig.normalizeOverrideMode("invalid"));
        assertNull(ChatWallpaperConfig.normalizeOverrideMode(null));
        assertEquals("0:-10042", ChatWallpaperConfig.dialogKey(0, -10042L));
        assertEquals("0:42", ChatWallpaperConfig.dialogKey(-3, 42L));
    }
}
