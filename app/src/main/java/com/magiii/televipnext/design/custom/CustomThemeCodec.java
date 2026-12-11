package com.magiii.televipnext.design.custom;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Portable single-file {@code .tvtheme.json} codec with native Android 12+ lossy WebP compression
 * for optional badge icons and header banners (<= 96 KB raw bytes per attachment).
 */
public final class CustomThemeCodec {

    public static final String FORMAT_ID = "televipnext_theme";
    public static final String FILE_EXTENSION = ".tvtheme.json";
    public static final int SCHEMA_VERSION = 1;
    public static final int MAX_JSON_BYTES = 320 * 1024;
    public static final int MAX_IMAGE_RAW_BYTES = 96 * 1024;
    public static final int MAX_BASE64_IMAGE_CHARS = 136 * 1024;
    public static final int MAX_BADGE_DIM_PX = 160;
    public static final int MAX_BANNER_WIDTH_PX = 960;
    public static final int MAX_BANNER_HEIGHT_PX = 240;

    private static final Gson PRETTY_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();
    private static final Gson COMPACT_GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    public static final class ParseResult {
        public final boolean valid;
        public final boolean unsupportedVersion;
        public final CustomThemeSpec theme;

        private ParseResult(boolean valid, boolean unsupportedVersion, CustomThemeSpec theme) {
            this.valid = valid;
            this.unsupportedVersion = unsupportedVersion;
            this.theme = theme;
        }

        public static ParseResult ok(CustomThemeSpec theme) {
            return new ParseResult(true, false, theme);
        }

        public static ParseResult invalid(boolean unsupportedVersion) {
            return new ParseResult(false, unsupportedVersion, null);
        }
    }

    private CustomThemeCodec() {}

    public static String exportToJson(CustomThemeSpec spec, boolean pretty) {
        CustomThemeSpec clean = spec != null ? spec.copy() : new CustomThemeSpec();
        clean.normalize();

        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT_ID);
        root.addProperty("version", SCHEMA_VERSION);
        root.add("theme", COMPACT_GSON.toJsonTree(clean));
        return (pretty ? PRETTY_GSON : COMPACT_GSON).toJson(root);
    }

    public static ParseResult parseFromJson(String rawJson) {
        if (rawJson == null) return ParseResult.invalid(false);
        String trimmed = rawJson.trim();
        if (trimmed.startsWith("\uFEFF")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) return ParseResult.invalid(false);
        if (trimmed.getBytes(StandardCharsets.UTF_8).length > MAX_JSON_BYTES) {
            return ParseResult.invalid(false);
        }

        JsonObject root;
        try {
            JsonElement el = JsonParser.parseString(trimmed);
            if (el == null || !el.isJsonObject()) return ParseResult.invalid(false);
            root = el.getAsJsonObject();
        } catch (Throwable ignored) {
            return ParseResult.invalid(false);
        }

        String format = root.has("format") && root.get("format").isJsonPrimitive()
                ? root.get("format").getAsString()
                : "";
        if (!FORMAT_ID.equals(format)) {
            return ParseResult.invalid(false);
        }

        int version = 0;
        if (root.has("version") && root.get("version").isJsonPrimitive()) {
            try {
                version = root.get("version").getAsInt();
            } catch (Throwable ignored) {}
        }
        if (version <= 0 || version > SCHEMA_VERSION) {
            return ParseResult.invalid(version > SCHEMA_VERSION);
        }

        JsonElement themeEl = root.get("theme");
        if (themeEl == null || !themeEl.isJsonObject()) {
            return ParseResult.invalid(false);
        }

        try {
            CustomThemeSpec spec = COMPACT_GSON.fromJson(themeEl, CustomThemeSpec.class);
            if (spec == null) return ParseResult.invalid(false);
            spec.normalize();
            if (!validateBase64Payload(spec.badgeImageWebpBase64)) {
                spec.badgeImageWebpBase64 = "";
            }
            if (!validateBase64Payload(spec.headerBannerWebpBase64)) {
                spec.headerBannerWebpBase64 = "";
            }
            return ParseResult.ok(spec);
        } catch (Throwable ignored) {
            return ParseResult.invalid(false);
        }
    }

    public static boolean validateBase64Payload(String b64) {
        if (b64 == null || b64.isEmpty()) return true;
        if (b64.length() > MAX_BASE64_IMAGE_CHARS) return false;
        try {
            byte[] decoded = Base64.getDecoder().decode(b64);
            return decoded.length > 0 && decoded.length <= MAX_IMAGE_RAW_BYTES;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Resizes {@code src} to fit within {@code maxW x maxH} and compresses it using native Android 12+
     * {@link Bitmap.CompressFormat#WEBP_LOSSY} until the raw payload fits within {@link #MAX_IMAGE_RAW_BYTES}.
     */
    public static String encodeBitmapToWebpBase64(Bitmap src, int maxW, int maxH) {
        if (src == null || src.isRecycled() || src.getWidth() <= 0 || src.getHeight() <= 0) {
            return "";
        }
        Bitmap scaled = scaleDownBitmap(src, Math.max(16, maxW), Math.max(16, maxH));
        try {
            int[] qualities = new int[]{82, 68, 54, 40, 28};
            @SuppressWarnings("deprecation")
            Bitmap.CompressFormat webpFormat = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                    ? Bitmap.CompressFormat.WEBP_LOSSY
                    : Bitmap.CompressFormat.WEBP;
            for (int q : qualities) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                if (scaled.compress(webpFormat, q, out)) {
                    byte[] bytes = out.toByteArray();
                    if (bytes.length > 0 && bytes.length <= MAX_IMAGE_RAW_BYTES) {
                        return Base64.getEncoder().encodeToString(bytes);
                    }
                }
            }
            return "";
        } finally {
            if (scaled != src && !scaled.isRecycled()) {
                scaled.recycle();
            }
        }
    }

    /** Decodes a previously validated Base64 WebP/PNG attachment safely with dimension guards. */
    public static Bitmap decodeBase64Bitmap(String b64) {
        if (b64 == null || b64.isEmpty() || b64.length() > MAX_BASE64_IMAGE_CHARS) {
            return null;
        }
        try {
            byte[] raw = Base64.getDecoder().decode(b64);
            if (raw.length == 0 || raw.length > MAX_IMAGE_RAW_BYTES) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                    || bounds.outWidth > 2048 || bounds.outHeight > 2048) {
                return null;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(raw, 0, raw.length, opts);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Bitmap scaleDownBitmap(Bitmap src, int maxW, int maxH) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxW && h <= maxH) return src;
        float ratio = Math.min((float) maxW / w, (float) maxH / h);
        int targetW = Math.max(1, Math.round(w * ratio));
        int targetH = Math.max(1, Math.round(h * ratio));
        return Bitmap.createScaledBitmap(src, targetW, targetH, true);
    }

    /** Generates a clean filesystem-safe filename ending in {@code .tvtheme.json}. */
    public static String buildExportFileName(CustomThemeSpec spec) {
        String raw = spec != null && spec.name != null ? spec.name.trim() : "custom";
        String safe = raw.replaceAll("[^a-zA-Z0-9._-]+", "_").replaceAll("^_+|_+$", "");
        if (safe.isEmpty()) safe = "custom";
        if (safe.length() > 32) safe = safe.substring(0, 32);
        return "TeleVipNext_" + safe + FILE_EXTENSION;
    }
}
