package com.magiii.televipnext.features.messages;

import org.junit.Test;

import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ZalgoSanitizerTest {

    @Test
    public void preservesNormalScriptsBidiPairsAndComplexEmoji() {
        String ascii = "Hello world! Testing Zalgo filter.";
        String viNfc = "Tiếng Việt có dấu rất đẹp: ệ, ừ, ự, ằ, ẫ, ợ.";
        String viNfd = "Tie\u0302\u0301ng Vie\u0302\u0323t: e\u0302\u0323 u\u031B\u0300";
        String thai = "สวัสดีครับ ภาษาไทย น้ำใจ";
        String arabic = "السَّلَامُ عَلَيْكُمْ";
        String persianZwnj = "من می‌خواهم بروم";
        String hindi = "नमस्ते दुनिया हिन्दी";
        String cjk = "这是一条普通的中文消息 日本語 한국어";
        String singleBasmala = "\uFDFD";
        String emoji = "👨\u200D👩\u200D👧\u200D👦 🏳\uFE0F\u200D🌈 1\uFE0F\u20E3 #\uFE0F\u20E3 ❤️ 👍🏽 ✨";
        String englandFlag = "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F";
        String pairedIsolate = "User \u2068العربية\u2069 joined";
        String pairedEmbed = "Tel \u202A+84 900 123\u202C ok";

        for (String sample : new String[]{
                ascii, viNfc, viNfd, thai, arabic, persianZwnj, hindi, cjk,
                singleBasmala, emoji, englandFlag, pairedIsolate, pairedEmbed
        }) {
            assertFalse("Must not touch normal text: " + sample, ZalgoSanitizer.needsSanitization(sample));
            assertEquals(sample, ZalgoSanitizer.sanitize(sample));
        }
    }

    @Test
    public void capsExcessiveCombiningMarksAndClosesBypasses() {
        String zalgo = "H\u0300\u0301\u0302\u0303\u0304\u0305i bold world";
        assertTrue(ZalgoSanitizer.needsSanitization(zalgo));

        ZalgoSanitizer.SanitizeResult res = ZalgoSanitizer.sanitizeWithMap(zalgo);
        assertTrue(res.modified);
        assertEquals("H\u0300\u0301i bold world", res.text);
        assertFalse("Sanitized output must be idempotent", ZalgoSanitizer.needsSanitization(res.text));

        int origBoldStart = zalgo.indexOf("bold");
        int[] remappedBold = ZalgoSanitizer.remapEntityRange(res.origToNew, origBoldStart, 4);
        assertEquals("bold", res.text.substring(remappedBold[0], remappedBold[0] + remappedBold[1]));

        int origSpanEnd = zalgo.indexOf(" ");
        int[] remappedSpan = ZalgoSanitizer.remapEntityRange(res.origToNew, 0, origSpanEnd);
        assertEquals("H\u0300\u0301i", res.text.substring(remappedSpan[0], remappedSpan[0] + remappedSpan[1]));

        int[] droppedRange = ZalgoSanitizer.remapEntityRange(res.origToNew, 4, 2);
        assertEquals(0, droppedRange[1]);

        // Zero-width interleaving bypass must not reset combining-mark counter
        String zwBypass = "a\u0301\u0302\u200B\u0303\u0304\u200B\u0305\u0306";
        String zwCleaned = ZalgoSanitizer.sanitize(zwBypass);
        assertEquals("a\u0301\u0302\u200B", zwCleaned);
        assertFalse(ZalgoSanitizer.needsSanitization(zwCleaned));

        // Orphan / whitespace-attached combining marks are stripped completely
        String orphan = "\u0301\u0302Hi \u0336\u0336there";
        String orphanCleaned = ZalgoSanitizer.sanitize(orphan);
        assertEquals("Hi there", orphanCleaned);
        assertFalse(ZalgoSanitizer.needsSanitization(orphanCleaned));
    }

    @Test
    public void stripsAnnoyingGroupNameOrnamentsBidiSpoofingAndInvisibleSpam() {
        // Archaic Cyrillic glitch circles (e.g. Д҉а҉н҉я҉) and decorative enclosing rings
        assertEquals("Даня", ZalgoSanitizer.sanitize("Д\u0489а\u0489н\u0489я\u0489"));
        assertEquals("King", ZalgoSanitizer.sanitize("K\u0488i\uA670n\uA671g\uA672"));
        assertEquals("Hello", ZalgoSanitizer.sanitize("H\u20DDe\u20DDl\u20DEl\u20DFo\u20E0"));
        assertEquals("Paren", ZalgoSanitizer.sanitize("P\u1ABEa\u1ABEr\u1ABEe\u1ABEn"));
        assertEquals("Ctrl", ZalgoSanitizer.sanitize("Ct\u009B\u0007rl"));
        assertEquals("A B", ZalgoSanitizer.sanitize("A\u0085B"));
        assertEquals("AB", ZalgoSanitizer.sanitize("A\u20E3B"));

        // Bidi force-overrides (RLO / LRO) and unmatched embeddings / isolates
        assertEquals("Admin", ZalgoSanitizer.sanitize("\u202EAdmin\u202D"));
        assertEquals("Troll name", ZalgoSanitizer.sanitize("Troll \u202Bname"));
        assertEquals("Troll name", ZalgoSanitizer.sanitize("Troll \u2067name"));
        assertEquals("AB", ZalgoSanitizer.sanitize("A\u202CB\u2069"));

        // Invisible fillers, CGJ, smuggled Unicode tags, and repeated wide ligatures
        assertEquals("Name", ZalgoSanitizer.sanitize("Na\u034F\u115F\u1160\u17B4\u180E\u2062\uFEFFme"));
        assertEquals("Hi", ZalgoSanitizer.sanitize("H\uDB40\uDC61\uDB40\uDC62i"));
        assertEquals("A\u3164B", ZalgoSanitizer.sanitize("A\u3164\u3164\u3164\u3164B"));
        assertEquals("A\u2800\u2800B", ZalgoSanitizer.sanitize("A\u2800\u2800\u2800\u2800\u2800B"));
        assertEquals("\uFDFD", ZalgoSanitizer.sanitize("\uFDFD\uFDFD\uFDFD\uFDFD"));
        assertEquals("A\u200BB", ZalgoSanitizer.sanitize("A\u200B\u200B\u200B\u200BB"));

        // Single-line display-name mode normalizes newlines and line separators to space
        assertEquals("Line1 Line2 Line3", ZalgoSanitizer.sanitizeSingleLine("Line1\nLine2\u2028Line3"));
        assertFalse(ZalgoSanitizer.needsSanitization(
                ZalgoSanitizer.sanitizeSingleLine("Line1\n\u202E\u0489Line2\u2029Line3"), true));

        // Idempotency when always-stripped char sits between duplicate zero-width chars
        String tricky = "a\u200B\u034F\u200Bb";
        String trickyCleaned = ZalgoSanitizer.sanitize(tricky);
        assertEquals("a\u200Bb", trickyCleaned);
        assertFalse(ZalgoSanitizer.needsSanitization(trickyCleaned));
    }

    static final class DummyTlEntity {
        int offset;
        int length;

        DummyTlEntity() {}

        DummyTlEntity(int offset, int length) {
            this.offset = offset;
            this.length = length;
        }
    }

    static final class DummyTlMessage {
        String message;
        ArrayList<Object> entities;
    }

    @Test
    public void sanitizeTlMessageClonesEntityListAndRemapsOffsetsSafely() {
        String raw = "H\u0300\u0301\u0302\u0303\u0304\u0305i bold";
        DummyTlEntity origEnt = new DummyTlEntity(raw.indexOf("bold"), 4);
        ArrayList<Object> origList = new ArrayList<>();
        origList.add(origEnt);

        DummyTlMessage msg = new DummyTlMessage();
        msg.message = raw;
        msg.entities = origList;

        ZalgoFilterHooks.sanitizeTlMessage(msg);

        assertEquals("H\u0300\u0301i bold", msg.message);
        assertNotSame(origList, msg.entities);
        assertEquals(1, msg.entities.size());
        DummyTlEntity updated = (DummyTlEntity) msg.entities.get(0);
        assertNotSame(origEnt, updated);
        assertEquals(raw.indexOf("bold"), origEnt.offset);
        assertEquals("bold", msg.message.substring(updated.offset, updated.offset + updated.length));
    }

    @Test
    public void sanitizeNonEmptyNamePreventsDeletedAccountFallbackWhileKeepingDeletedEmpty() {
        // Genuinely empty or null names (e.g. Deleted Account) must stay untouched.
        assertNull(ZalgoFilterHooks.sanitizeNonEmptyName(null));
        assertEquals("", ZalgoFilterHooks.sanitizeNonEmptyName(""));

        // Invisible-only / filler / whitespace / orphan-Zalgo names must never collapse to empty.
        String[] invisibleOnlyNames = {
                "\u115F",
                "\u1160",
                "\u115F\u1160",
                "\u034F",
                "\uFEFF",
                "\u0300\u0301\u0302\u0303\u0304",
                "\u0489\u20DD\u202E",
                "   ",
                "\n\t ",
                " \u115F\u034F\uFEFF "
        };
        for (String name : invisibleOnlyNames) {
            String sanitized = ZalgoFilterHooks.sanitizeNonEmptyName(name);
            assertEquals("Expected Braille blank fallback for invisible name", "\u2800", sanitized);
            assertFalse("Fallback must survive trim()", sanitized.trim().isEmpty());
            assertFalse("Fallback must be idempotent under ZalgoSanitizer",
                    ZalgoSanitizer.needsSanitization(sanitized, true));
        }

        // Fallback itself stays stable and normal Zalgo+text names still strip Zalgo cleanly.
        assertEquals("\u2800", ZalgoFilterHooks.sanitizeNonEmptyName("\u2800"));
        assertEquals("Alice", ZalgoFilterHooks.sanitizeNonEmptyName("Alice"));
        assertEquals("A\u0300\u0301lice",
                ZalgoFilterHooks.sanitizeNonEmptyName("A\u0300\u0301\u0302\u0303\u0304lice"));
        assertEquals("Даня", ZalgoFilterHooks.sanitizeNonEmptyName("Д\u0489а\u0489н\u0489я\u0489"));
        assertEquals("Line1 Line2", ZalgoFilterHooks.sanitizeNonEmptyName("Line1\n\u115FLine2"));
    }
}
