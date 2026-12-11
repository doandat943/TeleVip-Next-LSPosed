package com.magiii.televipnext.features.login;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Self-contained pure-Java ISO/IEC 18004 QR Code encoder (Byte mode, Error Correction Level M,
 * Versions 1..10) so QR login rendering has zero external library or host-obfuscation dependencies.
 */
public final class QrCodeEncoder {

    // EC Level M rows: { totalDataBytes, ecBytesPerBlock, g1Blocks, g1DataBytes, g2Blocks, g2DataBytes }
    private static final int[][] VERSION_SPECS_M = {
            null, // 1-based indexing
            { 16, 10, 1, 16, 0,  0 }, // v1  (21x21)
            { 28, 16, 1, 28, 0,  0 }, // v2  (25x25)
            { 44, 26, 1, 44, 0,  0 }, // v3  (29x29)
            { 64, 18, 2, 32, 0,  0 }, // v4  (33x33)
            { 86, 24, 2, 43, 0,  0 }, // v5  (37x37)
            { 108, 16, 4, 27, 0,  0 }, // v6  (41x41)
            { 124, 18, 4, 31, 0,  0 }, // v7  (45x45)
            { 154, 22, 2, 38, 2, 39 }, // v8  (49x49)
            { 182, 22, 3, 36, 2, 37 }, // v9  (53x53)
            { 216, 26, 4, 43, 1, 44 }, // v10 (57x57)
    };

    private static final int[][] ALIGNMENT_CENTERS = {
            null,
            {},
            { 6, 18 },
            { 6, 22 },
            { 6, 26 },
            { 6, 30 },
            { 6, 34 },
            { 6, 22, 38 },
            { 6, 24, 42 },
            { 6, 26, 46 },
            { 6, 28, 50 },
    };

    private static final int[] GF_EXP = new int[512];
    private static final int[] GF_LOG = new int[256];

    static {
        int x = 1;
        for (int i = 0; i < 255; i++) {
            GF_EXP[i] = x;
            GF_EXP[i + 255] = x;
            GF_LOG[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) {
                x ^= 0x11D;
            }
        }
    }

    private QrCodeEncoder() {}

    /** Encodes UTF-8 {@code text} into a square boolean QR module matrix ({@code true} = dark). */
    public static boolean[][] encode(String text) {
        if (text == null) {
            throw new IllegalArgumentException("QR text must not be null");
        }
        byte[] payload = text.getBytes(StandardCharsets.UTF_8);
        int version = selectVersion(payload.length);
        int[] spec = VERSION_SPECS_M[version];
        int totalDataBytes = spec[0];
        int ecLen = spec[1];
        int g1Blocks = spec[2];
        int g1Data = spec[3];
        int g2Blocks = spec[4];
        int g2Data = spec[5];

        byte[] dataCodewords = encodeByteModeData(payload, version, totalDataBytes);
        byte[] interleaved = interleaveWithEc(dataCodewords, ecLen, g1Blocks, g1Data, g2Blocks, g2Data);

        int size = 17 + 4 * version;
        boolean[][] isFunction = new boolean[size][size];
        boolean[][] base = new boolean[size][size];
        drawFunctionPatterns(base, isFunction, version, size);
        drawCodewords(base, isFunction, interleaved, size);

        int bestMask = 0;
        int bestPenalty = Integer.MAX_VALUE;
        boolean[][] bestMatrix = null;
        for (int mask = 0; mask < 8; mask++) {
            boolean[][] candidate = copyMatrix(base, size);
            applyMask(candidate, isFunction, mask, size);
            drawFormatBits(candidate, 0, mask, size); // Level M = 00
            int penalty = computePenalty(candidate, size);
            if (penalty < bestPenalty) {
                bestPenalty = penalty;
                bestMask = mask;
                bestMatrix = candidate;
            }
        }
        if (bestMatrix == null) {
            bestMatrix = copyMatrix(base, size);
            applyMask(bestMatrix, isFunction, bestMask, size);
            drawFormatBits(bestMatrix, 0, bestMask, size);
        }
        return bestMatrix;
    }

    /** Renders {@code text} as an ARGB_8888 bitmap with rounded data dots and crisp finder eyes. */
    public static Bitmap renderBitmap(String text, int targetPx, int fgColor, int bgColor) {
        boolean[][] matrix = encode(text);
        int modules = matrix.length;
        int quiet = 2;
        int totalModules = modules + quiet * 2;
        int outPx = Math.max(targetPx, totalModules * 6);
        float cell = outPx / (float) totalModules;

        Bitmap bmp = Bitmap.createBitmap(outPx, outPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(bgColor);

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(fgColor);
        paint.setStyle(Paint.Style.FILL);

        // Draw 3 rounded finder patterns as crisp nested concentric rounded squares
        drawFinderEye(canvas, paint, quiet * cell, quiet * cell, cell, fgColor, bgColor);
        drawFinderEye(canvas, paint, (quiet + modules - 7) * cell, quiet * cell, cell, fgColor, bgColor);
        drawFinderEye(canvas, paint, quiet * cell, (quiet + modules - 7) * cell, cell, fgColor, bgColor);

        paint.setColor(fgColor);
        float inset = cell * 0.08f;
        float dotRadius = cell * 0.36f;
        RectF rect = new RectF();
        for (int r = 0; r < modules; r++) {
            for (int c = 0; c < modules; c++) {
                if (!matrix[r][c] || isInsideFinder(r, c, modules)) continue;
                float left = (quiet + c) * cell + inset;
                float top = (quiet + r) * cell + inset;
                float right = (quiet + c + 1) * cell - inset;
                float bottom = (quiet + r + 1) * cell - inset;
                rect.set(left, top, right, bottom);
                canvas.drawRoundRect(rect, dotRadius, dotRadius, paint);
            }
        }
        return bmp;
    }

    private static boolean isInsideFinder(int r, int c, int n) {
        return (r < 7 && c < 7)
                || (r < 7 && c >= n - 7)
                || (r >= n - 7 && c < 7);
    }

    private static void drawFinderEye(
            Canvas canvas, Paint paint, float x, float y, float cell, int fgColor, int bgColor) {
        RectF outer = new RectF(x, y, x + 7f * cell, y + 7f * cell);
        paint.setColor(fgColor);
        canvas.drawRoundRect(outer, cell * 1.9f, cell * 1.9f, paint);

        RectF mid = new RectF(x + cell, y + cell, x + 6f * cell, y + 6f * cell);
        paint.setColor(bgColor);
        canvas.drawRoundRect(mid, cell * 1.25f, cell * 1.25f, paint);

        RectF core = new RectF(x + 2f * cell, y + 2f * cell, x + 5f * cell, y + 5f * cell);
        paint.setColor(fgColor);
        canvas.drawRoundRect(core, cell * 0.85f, cell * 0.85f, paint);
    }

    static int selectVersion(int byteCount) {
        for (int v = 1; v < VERSION_SPECS_M.length; v++) {
            int dataBytes = VERSION_SPECS_M[v][0];
            int countBits = v < 10 ? 8 : 16;
            int headerBits = 4 + countBits;
            int maxBytes = (dataBytes * 8 - headerBits) / 8;
            if (byteCount <= maxBytes) {
                return v;
            }
        }
        throw new IllegalArgumentException("Payload too large for QR v1..v10 EC-M: " + byteCount);
    }

    private static byte[] encodeByteModeData(byte[] payload, int version, int totalDataBytes) {
        BitBuffer bb = new BitBuffer(totalDataBytes * 8);
        bb.appendBits(0b0100, 4); // Byte mode indicator
        bb.appendBits(payload.length, version < 10 ? 8 : 16);
        for (byte b : payload) {
            bb.appendBits(b & 0xFF, 8);
        }
        int capacityBits = totalDataBytes * 8;
        int terminator = Math.min(4, capacityBits - bb.bitLen);
        if (terminator > 0) {
            bb.appendBits(0, terminator);
        }
        int rem = bb.bitLen % 8;
        if (rem != 0) {
            bb.appendBits(0, 8 - rem);
        }
        int padToggle = 0;
        while (bb.bitLen < capacityBits) {
            bb.appendBits((padToggle & 1) == 0 ? 0xEC : 0x11, 8);
            padToggle++;
        }
        return bb.toByteArray();
    }

    private static byte[] interleaveWithEc(
            byte[] data, int ecLen, int g1Blocks, int g1Data, int g2Blocks, int g2Data) {
        int totalBlocks = g1Blocks + g2Blocks;
        byte[][] dataBlocks = new byte[totalBlocks][];
        byte[][] ecBlocks = new byte[totalBlocks][];
        int[] genPoly = computeRsGenPoly(ecLen);

        int offset = 0;
        int maxDataLen = Math.max(g1Data, g2Data);
        for (int i = 0; i < totalBlocks; i++) {
            int len = (i < g1Blocks) ? g1Data : g2Data;
            byte[] block = Arrays.copyOfRange(data, offset, offset + len);
            offset += len;
            dataBlocks[i] = block;
            ecBlocks[i] = computeRsRemainder(block, genPoly, ecLen);
        }

        byte[] result = new byte[data.length + totalBlocks * ecLen];
        int pos = 0;
        for (int i = 0; i < maxDataLen; i++) {
            for (int b = 0; b < totalBlocks; b++) {
                if (i < dataBlocks[b].length) {
                    result[pos++] = dataBlocks[b][i];
                }
            }
        }
        for (int i = 0; i < ecLen; i++) {
            for (int b = 0; b < totalBlocks; b++) {
                result[pos++] = ecBlocks[b][i];
            }
        }
        return result;
    }

    private static int[] computeRsGenPoly(int degree) {
        int[] poly = new int[]{ 1 };
        for (int i = 0; i < degree; i++) {
            int[] next = new int[poly.length + 1];
            for (int j = 0; j < poly.length; j++) {
                int c = poly[j];
                next[j] ^= c;
                if (c != 0) {
                    next[j + 1] ^= GF_EXP[(GF_LOG[c] + i) % 255];
                }
            }
            poly = next;
        }
        return poly;
    }

    private static byte[] computeRsRemainder(byte[] data, int[] genPoly, int ecLen) {
        int[] rem = new int[ecLen];
        for (byte b : data) {
            int factor = (b & 0xFF) ^ rem[0];
            System.arraycopy(rem, 1, rem, 0, ecLen - 1);
            rem[ecLen - 1] = 0;
            if (factor != 0) {
                int logFactor = GF_LOG[factor];
                for (int j = 0; j < ecLen; j++) {
                    int coeff = genPoly[j + 1];
                    if (coeff != 0) {
                        rem[j] ^= GF_EXP[(logFactor + GF_LOG[coeff]) % 255];
                    }
                }
            }
        }
        byte[] out = new byte[ecLen];
        for (int i = 0; i < ecLen; i++) {
            out[i] = (byte) rem[i];
        }
        return out;
    }

    private static void drawFunctionPatterns(boolean[][] m, boolean[][] fn, int version, int sz) {
        for (int i = 0; i < sz; i++) {
            setFn(m, fn, 6, i, i % 2 == 0);
            setFn(m, fn, i, 6, i % 2 == 0);
        }
        drawFinder(m, fn, 0, 0, sz);
        drawFinder(m, fn, 0, sz - 7, sz);
        drawFinder(m, fn, sz - 7, 0, sz);

        int[] centers = ALIGNMENT_CENTERS[version];
        for (int r : centers) {
            for (int c : centers) {
                if ((r == 6 && c == 6)
                        || (r == 6 && c == centers[centers.length - 1])
                        || (r == centers[centers.length - 1] && c == 6)) {
                    continue;
                }
                drawAlignment(m, fn, r, c);
            }
        }

        // Reserve format information strips + fixed dark module
        for (int i = 0; i < 9; i++) {
            if (i != 6) {
                fn[8][i] = true;
                fn[i][8] = true;
            }
        }
        for (int i = 0; i < 8; i++) {
            fn[8][sz - 1 - i] = true;
            fn[sz - 1 - i][8] = true;
        }
        setFn(m, fn, sz - 8, 8, true);

        if (version >= 7) {
            drawVersionInfo(m, fn, version, sz);
        }
    }

    private static void drawFinder(boolean[][] m, boolean[][] fn, int top, int left, int sz) {
        for (int dr = -1; dr <= 7; dr++) {
            int r = top + dr;
            if (r < 0 || r >= sz) continue;
            for (int dc = -1; dc <= 7; dc++) {
                int c = left + dc;
                if (c < 0 || c >= sz) continue;
                int dist = Math.max(Math.abs(dr - 3), Math.abs(dc - 3));
                boolean dark = dist == 3 || dist <= 1;
                setFn(m, fn, r, c, dark);
            }
        }
    }

    private static void drawAlignment(boolean[][] m, boolean[][] fn, int row, int col) {
        for (int dr = -2; dr <= 2; dr++) {
            for (int dc = -2; dc <= 2; dc++) {
                int dist = Math.max(Math.abs(dr), Math.abs(dc));
                setFn(m, fn, row + dr, col + dc, dist != 1);
            }
        }
    }

    private static void drawVersionInfo(boolean[][] m, boolean[][] fn, int version, int sz) {
        int rem = version;
        for (int i = 0; i < 12; i++) {
            rem = (rem << 1) ^ (((rem >>> 11) & 1) * 0x1F25);
        }
        int bits = (version << 12) | rem;
        for (int i = 0; i < 18; i++) {
            boolean bit = ((bits >>> i) & 1) != 0;
            int a = sz - 11 + (i % 3);
            int b = i / 3;
            setFn(m, fn, a, b, bit);
            setFn(m, fn, b, a, bit);
        }
    }

    private static void setFn(boolean[][] m, boolean[][] fn, int r, int c, boolean val) {
        m[r][c] = val;
        fn[r][c] = true;
    }

    private static void drawCodewords(boolean[][] m, boolean[][] fn, byte[] data, int sz) {
        int bitIdx = 0;
        int totalBits = data.length * 8;
        int right = sz - 1;
        while (right >= 1) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < sz; vert++) {
                int row = ((right + 1) & 2) == 0 ? (sz - 1 - vert) : vert;
                for (int j = 0; j < 2; j++) {
                    int col = right - j;
                    if (!fn[row][col]) {
                        boolean bit = false;
                        if (bitIdx < totalBits) {
                            bit = ((data[bitIdx >>> 3] >>> (7 - (bitIdx & 7))) & 1) != 0;
                            bitIdx++;
                        }
                        m[row][col] = bit;
                    }
                }
            }
            right -= 2;
        }
    }

    private static void applyMask(boolean[][] m, boolean[][] fn, int mask, int sz) {
        for (int r = 0; r < sz; r++) {
            for (int c = 0; c < sz; c++) {
                if (fn[r][c]) continue;
                boolean invert = switch (mask) {
                    case 0 -> (r + c) % 2 == 0;
                    case 1 -> r % 2 == 0;
                    case 2 -> c % 3 == 0;
                    case 3 -> (r + c) % 3 == 0;
                    case 4 -> (r / 2 + c / 3) % 2 == 0;
                    case 5 -> (r * c) % 2 + (r * c) % 3 == 0;
                    case 6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0;
                    case 7 -> ((r + c) % 2 + (r * c) % 3) % 2 == 0;
                    default -> false;
                };
                if (invert) {
                    m[r][c] = !m[r][c];
                }
            }
        }
    }

    static void drawFormatBits(boolean[][] m, int ecLevelBits, int mask, int sz) {
        int data = (ecLevelBits << 3) | (mask & 7);
        int rem = data;
        for (int i = 0; i < 10; i++) {
            rem = (rem << 1) ^ (((rem >>> 9) & 1) * 0x537);
        }
        int bits = ((data << 10) | rem) ^ 0x5412;

        for (int i = 0; i <= 5; i++) m[8][i] = bit(bits, 14 - i);
        m[8][7] = bit(bits, 8);
        m[8][8] = bit(bits, 7);
        m[7][8] = bit(bits, 6);
        for (int i = 0; i <= 5; i++) m[i][8] = bit(bits, i);

        for (int i = 0; i < 7; i++) m[sz - 1 - i][8] = bit(bits, 14 - i);
        for (int i = 0; i < 8; i++) m[8][sz - 8 + i] = bit(bits, 7 - i);
        m[sz - 8][8] = true;
    }

    private static boolean bit(int v, int pos) {
        return ((v >>> pos) & 1) != 0;
    }

    private static int computePenalty(boolean[][] m, int sz) {
        int result = 0;
        // Rule 1: runs of 5+ same-color modules
        for (int r = 0; r < sz; r++) {
            result += countLineRuns(m, r, true, sz) + countLineRuns(m, r, false, sz);
        }
        // Rule 2: 2x2 same-color blocks
        for (int r = 0; r < sz - 1; r++) {
            for (int c = 0; c < sz - 1; c++) {
                boolean b = m[r][c];
                if (m[r][c + 1] == b && m[r + 1][c] == b && m[r + 1][c + 1] == b) {
                    result += 3;
                }
            }
        }
        // Rule 3: finder-like 1:1:3:1:1 patterns
        for (int r = 0; r < sz; r++) {
            result += countFinderPatternsInLine(m, r, true, sz)
                    + countFinderPatternsInLine(m, r, false, sz);
        }
        // Rule 4: dark ratio balance around 50%
        int dark = 0;
        for (int r = 0; r < sz; r++) {
            for (int c = 0; c < sz; c++) {
                if (m[r][c]) dark++;
            }
        }
        int total = sz * sz;
        int k = Math.abs(dark * 20 - total * 10) / total;
        result += k * 10;
        return result;
    }

    private static int countLineRuns(boolean[][] m, int fixed, boolean rowMode, int sz) {
        int pen = 0;
        boolean cur = false;
        int run = 0;
        for (int i = 0; i < sz; i++) {
            boolean val = rowMode ? m[fixed][i] : m[i][fixed];
            if (val == cur) {
                run++;
                if (run == 5) pen += 3;
                else if (run > 5) pen += 1;
            } else {
                cur = val;
                run = 1;
            }
        }
        return pen;
    }

    private static int countFinderPatternsInLine(boolean[][] m, int fixed, boolean rowMode, int sz) {
        int pen = 0;
        int hist = 0;
        for (int i = 0; i < sz; i++) {
            boolean dark = rowMode ? m[fixed][i] : m[i][fixed];
            hist = ((hist << 1) | (dark ? 1 : 0)) & 0x7FF;
            if (i >= 10 && (hist == 0b00001011101 || hist == 0b10111010000)) {
                pen += 40;
            }
        }
        return pen;
    }

    private static boolean[][] copyMatrix(boolean[][] src, int sz) {
        boolean[][] copy = new boolean[sz][sz];
        for (int r = 0; r < sz; r++) {
            System.arraycopy(src[r], 0, copy[r], 0, sz);
        }
        return copy;
    }

    private static final class BitBuffer {
        private byte[] buf;
        private int bitLen;

        BitBuffer(int capacityBits) {
            this.buf = new byte[(capacityBits + 7) / 8 + 4];
        }

        void appendBits(int val, int len) {
            for (int i = len - 1; i >= 0; i--) {
                if (((val >>> i) & 1) != 0) {
                    buf[bitLen >>> 3] |= (byte) (1 << (7 - (bitLen & 7)));
                }
                bitLen++;
            }
        }

        byte[] toByteArray() {
            return Arrays.copyOf(buf, (bitLen + 7) >>> 3);
        }
    }
}
