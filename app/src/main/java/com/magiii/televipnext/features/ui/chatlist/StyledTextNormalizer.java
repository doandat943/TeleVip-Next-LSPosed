package com.magiii.televipnext.features.ui.chatlist;

import java.text.Normalizer;

/**
 * Folds decorative/styled Unicode letters (Mathematical Bold/Italic/Script/Fraktur/Double-Struck/
 * Sans-Serif/Monospace, Circled/Squared/Parenthesized Latin, Small Caps, Fullwidth ASCII, and
 * combining diacritics) into plain searchable Latin characters so searching plain text matches
 * stylized Telegram display names and channel titles.
 */
public final class StyledTextNormalizer {

    private StyledTextNormalizer() {}

    /**
     * Converts decorative Unicode characters in {@code input} to their plain Latin/digit equivalents.
     * Preserves ordinary non-Latin scripts (Cyrillic, CJK, Arabic, Vietnamese base letters, etc.)
     * while folding stylized mathematical/circled/fullwidth forms.
     */
    public static String foldStyledLetters(String input) {
        if (input == null || input.isEmpty()) return input;

        StringBuilder sb = new StringBuilder(input.length());
        int len = input.length();
        for (int i = 0; i < len; ) {
            int cp = input.codePointAt(i);
            i += Character.charCount(cp);

            char mapped = mapStyledCodePoint(cp);
            if (mapped != 0) {
                sb.append(mapped);
            } else {
                sb.appendCodePoint(cp);
            }
        }
        String folded = sb.toString();
        // NFKD handles compatibility forms (fullwidth, superscript/subscript, ligatures, math variants)
        String nfkd = Normalizer.normalize(folded, Normalizer.Form.NFKD);
        StringBuilder out = new StringBuilder(nfkd.length());
        for (int i = 0; i < nfkd.length(); i++) {
            char c = nfkd.charAt(i);
            int type = Character.getType(c);
            // Strip combining marks only when decomposing decorative styled Latin
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK) {
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static char mapStyledCodePoint(int cp) {
        // Mathematical Alphanumeric Symbols (U+1D400..U+1D7FF)
        if (cp >= 0x1D400 && cp <= 0x1D7FF) {
            // Bold, Italic, Bold Italic, Script, Bold Script, Fraktur, Double-Struck, Bold Fraktur,
            // Sans-Serif, Sans Bold, Sans Italic, Sans Bold Italic, Monospace (blocks of 52 letters)
            int offset = cp - 0x1D400;
            if (offset < 13 * 52) {
                int inBlock = offset % 52;
                return inBlock < 26 ? (char) ('A' + inBlock) : (char) ('a' + (inBlock - 26));
            }
            // Mathematical digits (Bold, Double-Struck, Sans, Sans Bold, Monospace: U+1D7CE..U+1D7FF)
            if (cp >= 0x1D7CE && cp <= 0x1D7FF) {
                return (char) ('0' + ((cp - 0x1D7CE) % 10));
            }
        }
        // Letterlike symbols exceptions that sit outside U+1D400 block (Planck, Euler, Script/Fraktur holes)
        switch (cp) {
            case 0x2102: return 'C'; // ℂ
            case 0x210A: return 'g'; // ℊ
            case 0x210B: case 0x210C: case 0x210D: return 'H'; // ℋ ℌ ℍ
            case 0x210E: case 0x210F: return 'h'; // ℎ ℏ
            case 0x2110: case 0x2111: return 'I'; // ℐ ℑ
            case 0x2112: case 0x2113: return 'L'; // ℒ ℓ
            case 0x2115: return 'N'; // ℕ
            case 0x2119: return 'P'; // ℙ
            case 0x211A: return 'Q'; // ℚ
            case 0x211B: case 0x211C: case 0x211D: return 'R'; // ℛ ℜ ℝ
            case 0x2124: return 'Z'; // ℤ
            case 0x2128: return 'Z'; // ℨ
            case 0x212C: return 'B'; // ℬ
            case 0x212D: return 'C'; // ℭ
            case 0x212F: return 'e'; // ℯ
            case 0x2130: return 'E'; // ℰ
            case 0x2131: return 'F'; // ℱ
            case 0x2133: return 'M'; // ℳ
            case 0x2134: return 'o'; // ℴ
            default: break;
        }
        // Circled Latin Capital A-Z (Ⓐ..Ⓩ) & small a-z (ⓐ..ⓩ)
        if (cp >= 0x24B6 && cp <= 0x24CF) return (char) ('A' + (cp - 0x24B6));
        if (cp >= 0x24D0 && cp <= 0x24E9) return (char) ('a' + (cp - 0x24D0));
        // Parenthesized Latin small a-z (⒜..⒵)
        if (cp >= 0x249C && cp <= 0x24B5) return (char) ('a' + (cp - 0x249C));
        // Negative/Squared Latin Capital A-Z (🄰..🅉, 🅐..🅩, 🅰..🆉)
        if (cp >= 0x1F130 && cp <= 0x1F149) return (char) ('A' + (cp - 0x1F130));
        if (cp >= 0x1F150 && cp <= 0x1F169) return (char) ('A' + (cp - 0x1F150));
        if (cp >= 0x1F170 && cp <= 0x1F189) return (char) ('A' + (cp - 0x1F170));
        // Fullwidth ASCII letters & digits (Ａ..Ｚ, ａ..ｚ, ０..９)
        if (cp >= 0xFF21 && cp <= 0xFF3A) return (char) ('A' + (cp - 0xFF21));
        if (cp >= 0xFF41 && cp <= 0xFF5A) return (char) ('a' + (cp - 0xFF41));
        if (cp >= 0xFF10 && cp <= 0xFF19) return (char) ('0' + (cp - 0xFF10));
        // Common Latin Small Caps (ᴀ..ᴢ)
        switch (cp) {
            case 0x1D00: return 'a';
            case 0x0299: return 'b';
            case 0x1D04: return 'c';
            case 0x1D05: return 'd';
            case 0x1D07: return 'e';
            case 0xA730: return 'f';
            case 0x0262: return 'g';
            case 0x029C: return 'h';
            case 0x026A: return 'i';
            case 0x1D0A: return 'j';
            case 0x1D0B: return 'k';
            case 0x029F: return 'l';
            case 0x1D0D: return 'm';
            case 0x0274: return 'n';
            case 0x1D0F: return 'o';
            case 0x1D18: return 'p';
            case 0x0280: return 'r';
            case 0xA731: return 's';
            case 0x1D1B: return 't';
            case 0x1D1C: return 'u';
            case 0x1D20: return 'v';
            case 0x1D21: return 'w';
            case 0x028F: return 'y';
            case 0x1D22: return 'z';
            default: return 0;
        }
    }
}
