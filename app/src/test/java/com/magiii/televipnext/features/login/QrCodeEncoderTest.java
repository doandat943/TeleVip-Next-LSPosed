package com.magiii.televipnext.features.login;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QrCodeEncoderTest {

    @Test
    public void versionSelectionMatchesIso18004EcM() {
        assertEquals(1, QrCodeEncoder.selectVersion(14));
        assertEquals(2, QrCodeEncoder.selectVersion(15));
        assertEquals(3, QrCodeEncoder.selectVersion(42));
        assertEquals(4, QrCodeEncoder.selectVersion(60)); // typical tg://login?token=... length
        assertEquals(5, QrCodeEncoder.selectVersion(63));
        assertEquals(10, QrCodeEncoder.selectVersion(213));
    }

    @Test
    public void encodedLoginTokenMatrixHasValidFindersTimingAndFormat() {
        String url = "tg://login?token=AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA";
        boolean[][] m = QrCodeEncoder.encode(url);
        int n = m.length;
        assertEquals(33, n); // v4

        // Finder top-left 7x7 outer border & 3x3 center
        for (int i = 0; i < 7; i++) {
            assertTrue(m[0][i]);
            assertTrue(m[6][i]);
            assertTrue(m[i][0]);
            assertTrue(m[i][6]);
        }
        assertFalse(m[1][1]);
        assertTrue(m[3][3]);
        // Separator white
        assertFalse(m[7][0]);
        assertFalse(m[0][7]);

        // Timing pattern row/col 6
        for (int c = 8; c < n - 8; c++) {
            assertEquals(c % 2 == 0, m[6][c]);
            assertEquals(c % 2 == 0, m[c][6]);
        }

        // Fixed dark module (n-8, 8)
        assertTrue(m[n - 8][8]);
    }

    @Test
    public void roundTripIso18004DecodeAndRsSyndromeAcrossVersions() {
        String[] inputs = {
                "tg://login?token=A",
                "tg://login?token=AQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyA",
                "tg://login?token=" + "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_".repeat(2)
        };
        for (String expected : inputs) {
            boolean[][] m = QrCodeEncoder.encode(expected);
            String decoded = decodeQrEcM(m);
            assertEquals("Round-trip mismatch for " + expected, expected, decoded);
        }
    }

    private static String decodeQrEcM(boolean[][] m) {
        int n = m.length;
        int version = (n - 17) / 4;
        assertEquals(n, 17 + 4 * version);

        // Read copy 1 and copy 2 of format info (bit 14..0)
        int copy1 = 0;
        for (int i = 0; i <= 5; i++) copy1 = (copy1 << 1) | (m[8][i] ? 1 : 0);
        copy1 = (copy1 << 1) | (m[8][7] ? 1 : 0);
        copy1 = (copy1 << 1) | (m[8][8] ? 1 : 0);
        copy1 = (copy1 << 1) | (m[7][8] ? 1 : 0);
        for (int i = 5; i >= 0; i--) copy1 = (copy1 << 1) | (m[i][8] ? 1 : 0);

        int copy2 = 0;
        for (int i = 0; i < 7; i++) copy2 = (copy2 << 1) | (m[n - 1 - i][8] ? 1 : 0);
        for (int i = 0; i < 8; i++) copy2 = (copy2 << 1) | (m[8][n - 8 + i] ? 1 : 0);

        assertEquals("Format copies differ", copy1, copy2);
        int unmaskedFmt = copy1 ^ 0x5412;
        assertEquals("Format BCH check failed", 0, bchMod(unmaskedFmt, 0x537, 15, 11));
        int ecBits = (unmaskedFmt >>> 13) & 3;
        int mask = (unmaskedFmt >>> 10) & 7;
        assertEquals("Expected EC Level M (00)", 0, ecBits);

        boolean[][] fn = buildFunctionMask(version, n);
        int[] spec = specsM(version);
        int totalData = spec[0];
        int ecLen = spec[1];
        int g1Blocks = spec[2];
        int g1Data = spec[3];
        int g2Blocks = spec[4];
        int g2Data = spec[5];
        int totalBlocks = g1Blocks + g2Blocks;
        int totalCodewords = totalData + totalBlocks * ecLen;

        byte[] codewords = new byte[totalCodewords];
        int bitIdx = 0;
        int right = n - 1;
        while (right >= 1 && bitIdx < totalCodewords * 8) {
            if (right == 6) right = 5;
            for (int vert = 0; vert < n; vert++) {
                int r = ((right + 1) & 2) == 0 ? (n - 1 - vert) : vert;
                for (int j = 0; j < 2; j++) {
                    int c = right - j;
                    if (!fn[r][c] && bitIdx < totalCodewords * 8) {
                        boolean raw = m[r][c] ^ isMaskBit(mask, r, c);
                        if (raw) {
                            codewords[bitIdx >>> 3] |= (byte) (1 << (7 - (bitIdx & 7)));
                        }
                        bitIdx++;
                    }
                }
            }
            right -= 2;
        }
        assertEquals(totalCodewords * 8, bitIdx);

        // De-interleave data & EC blocks and verify RS zero syndrome
        byte[][] dBlocks = new byte[totalBlocks][];
        byte[][] eBlocks = new byte[totalBlocks][];
        for (int b = 0; b < totalBlocks; b++) {
            dBlocks[b] = new byte[b < g1Blocks ? g1Data : g2Data];
            eBlocks[b] = new byte[ecLen];
        }
        int pos = 0;
        int maxData = Math.max(g1Data, g2Data);
        for (int i = 0; i < maxData; i++) {
            for (int b = 0; b < totalBlocks; b++) {
                if (i < dBlocks[b].length) {
                    dBlocks[b][i] = codewords[pos++];
                }
            }
        }
        for (int i = 0; i < ecLen; i++) {
            for (int b = 0; b < totalBlocks; b++) {
                eBlocks[b][i] = codewords[pos++];
            }
        }
        for (int b = 0; b < totalBlocks; b++) {
            assertRsZeroSyndrome(dBlocks[b], eBlocks[b]);
        }

        byte[] fullData = new byte[totalData];
        int off = 0;
        for (int b = 0; b < totalBlocks; b++) {
            System.arraycopy(dBlocks[b], 0, fullData, off, dBlocks[b].length);
            off += dBlocks[b].length;
        }
        assertEquals("Expected Byte mode 0100", 0b0100, readBits(fullData, 0, 4));
        int countBits = version < 10 ? 8 : 16;
        int len = readBits(fullData, 4, countBits);
        byte[] out = new byte[len];
        int bitOff = 4 + countBits;
        for (int i = 0; i < len; i++) {
            out[i] = (byte) readBits(fullData, bitOff + i * 8, 8);
        }
        return new String(out, StandardCharsets.UTF_8);
    }

    private static int readBits(byte[] data, int bitOff, int count) {
        int val = 0;
        for (int i = 0; i < count; i++) {
            int p = bitOff + i;
            int bit = (data[p >>> 3] >>> (7 - (p & 7))) & 1;
            val = (val << 1) | bit;
        }
        return val;
    }

    private static int bchMod(int val, int poly, int nBits, int polyLen) {
        for (int shift = nBits - polyLen; shift >= 0; shift--) {
            if (((val >>> (shift + polyLen - 1)) & 1) != 0) {
                val ^= poly << shift;
            }
        }
        return val;
    }

    private static void assertRsZeroSyndrome(byte[] data, byte[] ec) {
        int[] gfExp = new int[512];
        int[] gfLog = new int[256];
        int x = 1;
        for (int i = 0; i < 255; i++) {
            gfExp[i] = x;
            gfExp[i + 255] = x;
            gfLog[x] = i;
            x <<= 1;
            if ((x & 0x100) != 0) x ^= 0x11D;
        }
        for (int j = 0; j < ec.length; j++) {
            int sum = 0;
            int root = gfExp[j];
            for (byte b : data) {
                sum = (sum == 0 ? 0 : gfExp[(gfLog[sum] + gfLog[root]) % 255]) ^ (b & 0xFF);
            }
            for (byte b : ec) {
                sum = (sum == 0 ? 0 : gfExp[(gfLog[sum] + gfLog[root]) % 255]) ^ (b & 0xFF);
            }
            assertEquals("Non-zero RS syndrome at root " + j, 0, sum);
        }
    }

    private static boolean isMaskBit(int mask, int r, int c) {
        return switch (mask) {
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
    }

    private static boolean[][] buildFunctionMask(int version, int sz) {
        boolean[][] fn = new boolean[sz][sz];
        for (int i = 0; i < sz; i++) {
            fn[6][i] = true;
            fn[i][6] = true;
        }
        int[][] corners = { {0, 0}, {0, sz - 7}, {sz - 7, 0} };
        for (int[] cr : corners) {
            for (int dr = -1; dr <= 7; dr++) {
                for (int dc = -1; dc <= 7; dc++) {
                    int r = cr[0] + dr, c = cr[1] + dc;
                    if (r >= 0 && r < sz && c >= 0 && c < sz) fn[r][c] = true;
                }
            }
        }
        int[][] align = {
                null, {}, {6, 18}, {6, 22}, {6, 26}, {6, 30}, {6, 34},
                {6, 22, 38}, {6, 24, 42}, {6, 26, 46}, {6, 28, 50}
        };
        int[] cs = align[version];
        for (int r : cs) {
            for (int c : cs) {
                if ((r == 6 && c == 6) || (r == 6 && c == cs[cs.length - 1])
                        || (r == cs[cs.length - 1] && c == 6)) continue;
                for (int dr = -2; dr <= 2; dr++) {
                    for (int dc = -2; dc <= 2; dc++) fn[r + dr][c + dc] = true;
                }
            }
        }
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
        fn[sz - 8][8] = true;
        if (version >= 7) {
            for (int i = 0; i < 18; i++) {
                int a = sz - 11 + (i % 3), b = i / 3;
                fn[a][b] = true;
                fn[b][a] = true;
            }
        }
        return fn;
    }

    private static int[] specsM(int version) {
        return switch (version) {
            case 1 -> new int[]{16, 10, 1, 16, 0, 0};
            case 2 -> new int[]{28, 16, 1, 28, 0, 0};
            case 3 -> new int[]{44, 26, 1, 44, 0, 0};
            case 4 -> new int[]{64, 18, 2, 32, 0, 0};
            case 5 -> new int[]{86, 24, 2, 43, 0, 0};
            case 6 -> new int[]{108, 16, 4, 27, 0, 0};
            case 7 -> new int[]{124, 18, 4, 31, 0, 0};
            case 8 -> new int[]{154, 22, 2, 38, 2, 39};
            case 9 -> new int[]{182, 22, 3, 36, 2, 37};
            case 10 -> new int[]{216, 26, 4, 43, 1, 44};
            default -> throw new IllegalArgumentException();
        };
    }
}
