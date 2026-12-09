package com.magiii.televipnext.features.ui;

import android.graphics.Typeface;
import android.os.Build;
import android.text.TextPaint;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Locale;

/**
 * 4-stage font validator (size bounds, pure-Java SFNT magic &amp; {@code fvar} variable-font
 * detection, Android {@link Typeface.Builder} load, and {@link TextPaint} metrics sanity) plus
 * Telegram asset path classification/bypass guards.
 */
public final class CustomFontValidator {

    public static final int MIN_FONT_BYTES = 1024;
    public static final int MAX_FONT_BYTES = 50 * 1024 * 1024;

    public static final int SLOT_NONE = -1;
    public static final int SLOT_REGULAR = 0;
    public static final int SLOT_BOLD = 1;
    public static final int SLOT_ITALIC = 2;
    public static final int SLOT_BOLD_ITALIC = 3;
    public static final int SLOT_MONO = 4;

    public static final class SfntInfo {
        public final boolean valid;
        public final boolean isVariableFont;
        public final boolean isCollection;
        public final String format;

        public SfntInfo(boolean valid, boolean isVariableFont, boolean isCollection, String format) {
            this.valid = valid;
            this.isVariableFont = isVariableFont;
            this.isCollection = isCollection;
            this.format = format;
        }
    }

    public static final class ValidationResult {
        public final boolean valid;
        public final boolean isVariableFont;
        public final String errorCode;

        public ValidationResult(boolean valid, boolean isVariableFont, String errorCode) {
            this.valid = valid;
            this.isVariableFont = isVariableFont;
            this.errorCode = errorCode;
        }
    }

    private CustomFontValidator() {}

    /**
     * Pure-Java SFNT header inspector: verifies TrueType ({@code 0x00010000} / {@code true}),
     * OpenType CFF ({@code OTTO}), or TrueType Collection ({@code ttcf}) magic bytes and scans
     * the table directory for the {@code fvar} variable-font table.
     */
    public static SfntInfo inspectSfntHeader(byte[] data) {
        if (data == null || data.length < 12) {
            return new SfntInfo(false, false, false, "truncated");
        }
        int b0 = data[0] & 0xFF;
        int b1 = data[1] & 0xFF;
        int b2 = data[2] & 0xFF;
        int b3 = data[3] & 0xFF;

        boolean isTrueType = (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00)
                || (b0 == 't' && b1 == 'r' && b2 == 'u' && b3 == 'e');
        boolean isOpenType = (b0 == 'O' && b1 == 'T' && b2 == 'T' && b3 == 'O');
        boolean isTtc = (b0 == 't' && b1 == 't' && b2 == 'c' && b3 == 'f');

        if (!isTrueType && !isOpenType && !isTtc) {
            return new SfntInfo(false, false, false, "bad_magic");
        }
        if (isTtc) {
            // Validate TTC version (1.0 or 2.0) and font count >= 1
            int major = ((data[4] & 0xFF) << 8) | (data[5] & 0xFF);
            int numFonts = readInt32BE(data, 8);
            if ((major != 1 && major != 2) || numFonts <= 0 || numFonts > 256) {
                return new SfntInfo(false, false, true, "bad_ttc");
            }
            return new SfntInfo(true, false, true, "ttc");
        }

        int numTables = ((data[4] & 0xFF) << 8) | (data[5] & 0xFF);
        if (numTables <= 0 || numTables > 512) {
            return new SfntInfo(false, false, false, "bad_tables");
        }

        boolean hasFvar = false;
        int tableDirEnd = Math.min(data.length, 12 + numTables * 16);
        for (int off = 12; off + 16 <= tableDirEnd; off += 16) {
            if (data[off] == 'f' && data[off + 1] == 'v'
                    && data[off + 2] == 'a' && data[off + 3] == 'r') {
                hasFvar = true;
                break;
            }
        }
        return new SfntInfo(true, hasFvar, false, isOpenType ? "otf" : "ttf");
    }

    /**
     * Full 4-stage Android validation of an imported font file on disk.
     */
    public static ValidationResult validateFontFile(File file) {
        if (file == null || !file.isFile()) {
            return new ValidationResult(false, false, "missing");
        }
        long len = file.length();
        if (len < MIN_FONT_BYTES || len > MAX_FONT_BYTES) {
            return new ValidationResult(false, false, "size");
        }

        byte[] header = new byte[(int) Math.min(len, 4096)];
        try (InputStream is = new FileInputStream(file)) {
            int off = 0;
            while (off < header.length) {
                int n = is.read(header, off, header.length - off);
                if (n <= 0) break;
                off += n;
            }
            if (off < 12) return new ValidationResult(false, false, "truncated");
        } catch (Throwable t) {
            return new ValidationResult(false, false, "io");
        }

        SfntInfo info = inspectSfntHeader(header);
        if (!info.valid) {
            return new ValidationResult(false, false, info.format);
        }

        try {
            Typeface tf = buildTypefaceSafe(file, null);
            if (tf == null) {
                return new ValidationResult(false, false, "typeface_null");
            }
            TextPaint tp = new TextPaint();
            tp.setTextSize(32f);
            tp.setTypeface(tf);
            float w = tp.measureText("Ag01");
            float lineH = tp.descent() - tp.ascent();
            if (Float.isNaN(w) || Float.isInfinite(w) || w <= 0f
                    || Float.isNaN(lineH) || Float.isInfinite(lineH) || lineH <= 0f) {
                return new ValidationResult(false, false, "metrics");
            }
            return new ValidationResult(true, info.isVariableFont, null);
        } catch (Throwable t) {
            return new ValidationResult(false, false, "runtime");
        }
    }

    public static Typeface buildTypefaceSafe(File file, String variationSettings) {
        if (file == null || !file.isFile()) return null;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Typeface.Builder builder = new Typeface.Builder(file);
                if (variationSettings != null && !variationSettings.isEmpty()
                        && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    builder.setFontVariationSettings(variationSettings);
                }
                return builder.build();
            }
            return Typeface.createFromFile(file);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Special symbol / numeric / branded Telegram fonts that MUST NEVER be overridden.
     */
    public static boolean isBypassedAssetPath(String assetPath) {
        if (assetPath == null || assetPath.isEmpty()) return true;
        String lower = assetPath.toLowerCase(Locale.ROOT);
        return lower.contains("gram.ttf")
                || lower.contains("num.otf")
                || lower.contains("mw_bold")
                || lower.contains("emoji")
                || lower.contains("notocoloremoji");
    }

    /**
     * Classifies Telegram's internal {@code fonts/...} asset path into one of our font slots.
     */
    public static int classifyAssetSlot(String assetPath) {
        if (isBypassedAssetPath(assetPath)) return SLOT_NONE;
        String lower = assetPath.toLowerCase(Locale.ROOT);
        if (lower.contains("mono")) return SLOT_MONO;
        if (lower.contains("mediumitalic") || lower.contains("bolditalic") || lower.contains("bold_italic")) {
            return SLOT_BOLD_ITALIC;
        }
        if (lower.contains("italic")) return SLOT_ITALIC;
        if (lower.contains("medium") || lower.contains("bold")) return SLOT_BOLD;
        if (lower.contains("regular") || lower.contains("light") || lower.contains("roboto") || lower.contains("sans")) {
            return SLOT_REGULAR;
        }
        return SLOT_NONE;
    }

    private static int readInt32BE(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24)
                | ((b[off + 1] & 0xFF) << 16)
                | ((b[off + 2] & 0xFF) << 8)
                | (b[off + 3] & 0xFF);
    }
}
