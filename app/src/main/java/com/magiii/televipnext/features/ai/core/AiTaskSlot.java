package com.magiii.televipnext.features.ai.core;

import java.util.Locale;

/**
 * Task-based routing slots for TeleVip AI Core.
 * Any unassigned specialized slot inherits {@link #DEFAULT_CHAT} automatically so
 * users only need a single configured AI Profile to power every AI feature.
 */
public enum AiTaskSlot {
    DEFAULT_CHAT("default"),
    FAST_TRANSLATE("translate"),
    DEEP_SUMMARY("summary"),
    VISION_OCR("vision"),
    AUDIO_STT("audio");

    public final String id;

    AiTaskSlot(String id) {
        this.id = id;
    }

    public static AiTaskSlot fromId(String raw) {
        if (raw == null) return DEFAULT_CHAT;
        String clean = raw.trim().toLowerCase(Locale.US);
        for (AiTaskSlot s : values()) {
            if (s.id.equals(clean)) return s;
        }
        return DEFAULT_CHAT;
    }
}
