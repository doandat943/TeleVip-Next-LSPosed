package com.magiii.televipnext.features.filters;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MessageFilterExtensionsTest {

    @Test
    public void plainTextWordlist_parsesCommentsAndDeduplicates() {
        String raw = "# Anti-AD list\n"
                + "// comment line\n"
                + "! adblock comment\n"
                + "  casino  \n"
                + "HITCLUB\n"
                + "casino\n"
                + "\n"
                + "promo_link\n";
        List<String> tokens = FilterListImporter.parsePlainTextWordlist(raw);
        assertEquals(3, tokens.size());
        assertEquals("casino", tokens.get(0));
        assertEquals("HITCLUB", tokens.get(1));
        assertEquals("promo_link", tokens.get(2));
    }

    @Test
    public void stateCopy_preservesQuoteMaskReactionsAndPublicSearchFlags() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        st.quoteMaskEnabled = true;
        st.blockShadowBannedReactions = true;
        st.filterPublicSearchChannels = false;

        MessageFilterConfig.State copy = st.copy();
        assertTrue(copy.quoteMaskEnabled);
        assertTrue(copy.blockShadowBannedReactions);
        assertFalse(copy.filterPublicSearchChannels);
    }

    @Test
    public void publicSearchRuleMatcher_catchesSpamText() {
        MessageFilterConfig.State st = new MessageFilterConfig.State();
        st.enabled = true;
        MessageFilterConfig.FilterRule r = new MessageFilterConfig.FilterRule("crypto giveaway");
        r.ensureDefaults();
        st.rules.add(r);

        assertTrue(MessageFilterExtensions.matchesAnyActiveKeywordRule("Join our CRYPTO GIVEAWAY now!", st));
        assertFalse(MessageFilterExtensions.matchesAnyActiveKeywordRule("Normal artwork #pixiv", st));
    }
}
