package com.magiii.televipnext.features.messages;

import org.junit.Test;

import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

public class ZalgoSanitizerTest {

    @Test
    public void preservesNormalScriptsVietnameseThaiArabicAndEmoji() {
        String ascii = "Hello world! Testing Zalgo filter.";
        String viNfc = "Tiếng Việt có dấu rất đẹp: ệ, ừ, ự, ằ, ẫ, ợ.";
        String viNfd = "Tie\u0302\u0301ng Vie\u0302\u0323t: e\u0302\u0323 u\u031B\u0300";
        String thai = "สวัสดีครับ ภาษาไทย น้ำใจ";
        String arabic = "السَّلَامُ عَلَيْكُمْ";
        String emoji = "👨\u200D👩\u200D👧\u200D👦 ❤️ 👍🏽 ✨";

        for (String sample : new String[]{ascii, viNfc, viNfd, thai, arabic, emoji}) {
            assertFalse("Must not touch normal text: " + sample, ZalgoSanitizer.needsSanitization(sample));
            assertEquals(sample, ZalgoSanitizer.sanitize(sample));
        }
    }

    @Test
    public void capsExcessiveCombiningMarksAndRemapsEntityOffsets() {
        String zalgo = "H\u0300\u0301\u0302\u0303\u0304\u0305i bold world";
        assertTrue(ZalgoSanitizer.needsSanitization(zalgo));

        ZalgoSanitizer.SanitizeResult res = ZalgoSanitizer.sanitizeWithMap(zalgo);
        assertTrue(res.modified);
        assertEquals("H\u0300\u0301i bold world", res.text);
        assertFalse("Sanitized output must be idempotent", ZalgoSanitizer.needsSanitization(res.text));

        // Entity covering "bold" in original string
        int origBoldStart = zalgo.indexOf("bold");
        int[] remappedBold = ZalgoSanitizer.remapEntityRange(res.origToNew, origBoldStart, 4);
        assertEquals("bold", res.text.substring(remappedBold[0], remappedBold[0] + remappedBold[1]));

        // Entity spanning from "H..." through "i"
        int origSpanEnd = zalgo.indexOf(" ");
        int[] remappedSpan = ZalgoSanitizer.remapEntityRange(res.origToNew, 0, origSpanEnd);
        assertEquals("H\u0300\u0301i", res.text.substring(remappedSpan[0], remappedSpan[0] + remappedSpan[1]));

        // Entity covering only dropped combining marks -> collapses to length 0
        int droppedStart = 4; // marks 3..5 were stripped
        int[] droppedRange = ZalgoSanitizer.remapEntityRange(res.origToNew, droppedStart, 2);
        assertEquals(0, droppedRange[1]);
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
}
