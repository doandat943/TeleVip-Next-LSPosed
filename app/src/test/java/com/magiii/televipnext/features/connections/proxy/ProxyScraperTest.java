package com.magiii.televipnext.features.connections.proxy;

import android.content.Context;
import android.view.View;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ProxyScraperTest {

    // Mock nested MTProto message hierarchy mirroring TLRPC$Message -> reply_markup -> rows -> buttons -> url
    @SuppressWarnings("unused")
    private static final class MockButtonUrl {
        final String text = "Connect";
        final String url;

        MockButtonUrl(String url) {
            this.url = url;
        }
    }

    @SuppressWarnings("unused")
    private static final class MockButtonRow {
        final List<MockButtonUrl> buttons;

        MockButtonRow(MockButtonUrl... buttons) {
            this.buttons = Arrays.asList(buttons);
        }
    }

    @SuppressWarnings("unused")
    private static final class MockReplyMarkup {
        final List<MockButtonRow> rows;

        MockReplyMarkup(MockButtonRow... rows) {
            this.rows = Arrays.asList(rows);
        }
    }

    @SuppressWarnings("unused")
    private static final class MockTextUrlEntity {
        final String url;

        MockTextUrlEntity(String url) {
            this.url = url;
        }
    }

    @SuppressWarnings("unused")
    private static final class MockMessage {
        final String message;
        final List<MockTextUrlEntity> entities;
        final MockReplyMarkup reply_markup;
        MockMessage selfCycle;

        MockMessage(String message, List<MockTextUrlEntity> entities, MockReplyMarkup replyMarkup) {
            this.message = message;
            this.entities = entities;
            this.reply_markup = replyMarkup;
        }
    }

    @Test
    public void extractProxiesFromMessagesPreservesNewestFirstDeduplicatesAndHandlesCycles() {
        // MTProto messages.getHistory returns newest message at index 0
        MockMessage newest = new MockMessage(
                "Server: Unknown\nPort: 4455\n@ProxyMTProto",
                Collections.emptyList(),
                new MockReplyMarkup(new MockButtonRow(
                        new MockButtonUrl("https://t.me/proxy?server=jadaid.pspro9.co.uk&port=4455&secret=dd104462821249bd7ac519130220c25d09"),
                        new MockButtonUrl("https://t.me/proxy?server=Support.InfinityHalo.co.uk.&port=8443&secret=eeNEgYdJvXrFGRMCIMJdCQ")
                )));
        newest.selfCycle = newest; // verify cycle guard prevents infinite recursion

        MockMessage middle = new MockMessage(
                "Mirror link: tg://proxy?server=support.infinityhalo.co.uk&port=8443&secret=eeNEgYdJvXrFGRMCIMJdCQ",
                Collections.singletonList(new MockTextUrlEntity(
                        "https://telegram.me/proxy?server=91.98.97.225&port=8443&secret=eeNEgYdJvXrFGRMCIMJdCQ")),
                null);

        MockMessage oldest = new MockMessage(
                "Older proxy",
                Collections.emptyList(),
                new MockReplyMarkup(new MockButtonRow(
                        new MockButtonUrl("HTTPS://T.ME/PROXY?server=old.example.com&port=443&secret=ee11111111111111111111111111111111")
                )));

        List<ProxyScraper.ScrapedProxy> proxies = ProxyScraperParser.extractProxiesFromMessages(
                Arrays.asList(newest, middle, oldest), 30);

        assertEquals(4, proxies.size());
        assertEquals("jadaid.pspro9.co.uk", proxies.get(0).server);
        assertEquals(4455, proxies.get(0).port);

        // Trailing dot stripped & duplicate in middle message skipped
        assertEquals("Support.InfinityHalo.co.uk", proxies.get(1).server);
        assertEquals(8443, proxies.get(1).port);

        // Extracted from text URL entity
        assertEquals("91.98.97.225", proxies.get(2).server);

        // Mixed-case scheme/host extracted from oldest message last
        assertEquals("old.example.com", proxies.get(3).server);
        assertEquals(443, proxies.get(3).port);
    }

    @Test
    public void extractProxiesFromMessagesRespectsMaxCountAndHandlesEmptyInput() {
        assertTrue(ProxyScraperParser.extractProxiesFromMessages(null, 10).isEmpty());
        assertTrue(ProxyScraperParser.extractProxiesFromMessages(Collections.emptyList(), 10).isEmpty());

        List<MockMessage> msgs = new ArrayList<>();
        msgs.add(new MockMessage("https://t.me/proxy?server=a.test&port=443&secret=1111111111111111", null, null));
        msgs.add(new MockMessage("https://t.me/proxy?server=b.test&port=443&secret=2222222222222222", null, null));
        msgs.add(new MockMessage("https://t.me/proxy?server=c.test&port=443&secret=3333333333333333", null, null));

        List<ProxyScraper.ScrapedProxy> capped = ProxyScraperParser.extractProxiesFromMessages(msgs, 2);
        assertEquals(2, capped.size());
        assertEquals("a.test", capped.get(0).server);
        assertEquals("b.test", capped.get(1).server);
    }

    @Test
    public void parseProxyUrlPreservesBase64PlusAndDecodesPercentEscapes() {
        ProxyScraper.ScrapedProxy sp = ProxyScraperParser.parseProxyUrl(
                "https://t.me/proxy?server=host.example.com.&port=443&secret=eeAB+CD%2FEF%3D%3D");
        assertNotNull(sp);
        assertEquals("host.example.com", sp.server);
        assertEquals(443, sp.port);
        assertEquals("eeAB+CD/EF==", sp.secret);
        assertEquals(
                "https://t.me/proxy?server=host.example.com&port=443&secret=eeAB%2BCD%2FEF%3D%3D",
                sp.canonicalUrl);
    }

    @Test
    public void parseProxyUrlRejectsInvalidEntries() {
        assertNull(ProxyScraperParser.parseProxyUrl(null));
        assertNull(ProxyScraperParser.parseProxyUrl("https://t.me/proxy"));
        assertNull(ProxyScraperParser.parseProxyUrl("https://t.me/proxy?server=a.com&port=0&secret=1234567890"));
        assertNull(ProxyScraperParser.parseProxyUrl("https://t.me/proxy?server=a.com&port=70000&secret=1234567890"));
        assertNull(ProxyScraperParser.parseProxyUrl("https://t.me/proxy?server=a.com&port=abc&secret=1234567890"));
        assertNull(ProxyScraperParser.parseProxyUrl("https://t.me/proxy?server=a.com&port=443&secret=short"));
        assertNull(ProxyScraperParser.parseProxyUrl("https://t.me/proxy?server=...&port=443&secret=1234567890"));
        assertNull(ProxyScraperParser.parseProxyUrl("https://t.me/proxy?server=a.com&port=443"));
    }

    @Test
    public void percentDecodeHandlesMalformedSequencesSafely() {
        assertEquals("abc+def/ghi=", ProxyScraperParser.percentDecode("abc+def%2Fghi%3D"));
        assertEquals("100%ZZok", ProxyScraperParser.percentDecode("100%ZZok"));
        assertEquals("trail%", ProxyScraperParser.percentDecode("trail%"));
    }

    @Test
    public void configParsesNormalizesMergesAndFormatsChannels() {
        assertEquals(
                Collections.singletonList("ProxyMTProto"),
                ProxyScraperConfig.parseChannelUsernames(null));
        assertEquals(
                Collections.singletonList("ProxyMTProto"),
                ProxyScraperConfig.parseChannelUsernames("   ,,, invalid! @ab "));
        assertTrue(ProxyScraperConfig.parseValidTokens("   ,,, invalid! @ab ").isEmpty());

        List<String> parsed = ProxyScraperConfig.parseChannelUsernames(
                "@ProxyMTProto, https://t.me/s/TelMTProto\n"
                        + "http://telegram.me/mtproto_proxy/12345; "
                        + "tg://resolve?domain=proxymtproto "
                        + "bad-name 123invalid Valid_Channel_99");
        assertEquals(
                Arrays.asList("ProxyMTProto", "TelMTProto", "mtproto_proxy", "Valid_Channel_99"),
                parsed);

        assertEquals("@ProxyMTProto", ProxyScraperConfig.formatChannelsBadge(Collections.singletonList("ProxyMTProto")));
        assertEquals("@ProxyMTProto +3", ProxyScraperConfig.formatChannelsBadge(parsed));
        assertEquals("Off", ProxyScraperConfig.formatSummaryLabel(false, parsed, "Off"));
        assertEquals("@ProxyMTProto +3", ProxyScraperConfig.formatSummaryLabel(true, parsed, "Off"));

        assertEquals(false, ProxyScraperConfig.isCustomized(Collections.singletonList("ProxyMTProto")));
        assertEquals(false, ProxyScraperConfig.canRemoveChannel(Collections.singletonList("ProxyMTProto"), "ProxyMTProto"));
        assertTrue(ProxyScraperConfig.isCustomized(Collections.singletonList("TelMTProto")));
        assertTrue(ProxyScraperConfig.canRemoveChannel(Collections.singletonList("TelMTProto"), "TelMTProto"));
        assertTrue(ProxyScraperConfig.isCustomized(parsed));

        // Merge additions, detect duplicates & invalid entries
        ProxyScraperConfig.MergeResult addRes = ProxyScraperConfig.mergeChannels(
                Collections.singletonList("ProxyMTProto"),
                "@proxymtproto, https://t.me/TelMTProto, bad!");
        assertEquals(1, addRes.addedCount);
        assertEquals(1, addRes.duplicateCount);
        assertEquals(1, addRes.invalidCount);
        assertEquals(Arrays.asList("ProxyMTProto", "TelMTProto"), addRes.channels);

        // Removing the only remaining custom channel falls back cleanly to @ProxyMTProto
        assertEquals(
                Collections.singletonList("TelMTProto"),
                ProxyScraperConfig.removeChannelFromList(addRes.channels, "ProxyMTProto"));
        assertEquals(
                Collections.singletonList("ProxyMTProto"),
                ProxyScraperConfig.removeChannelFromList(Collections.singletonList("TelMTProto"), "TelMTProto"));

        // Enforce MAX_SOURCE_CHANNELS cap
        List<String> ten = Arrays.asList("Chan01", "Chan02", "Chan03", "Chan04", "Chan05",
                "Chan06", "Chan07", "Chan08", "Chan09", "Chan10");
        ProxyScraperConfig.MergeResult capRes = ProxyScraperConfig.mergeChannels(ten, "@Chan11");
        assertEquals(0, capRes.addedCount);
        assertTrue(capRes.limitReached);
        assertEquals(10, capRes.channels.size());
    }

    @Test
    public void extractChannelsForPasteAndPruneWorkCleanly() {
        assertEquals("@TelMTProto",
                ProxyScraperConfig.extractChannelsForPaste("https://t.me/s/TelMTProto/9921"));
        assertEquals("@FastProxy, @TelMTProto",
                ProxyScraperConfig.extractChannelsForPaste(
                        "Check @FastProxy or https://t.me/TelMTProto and ignore https://t.me/proxy?server=1.1.1.1&port=443&secret=12345678"));
        assertEquals("@ValidChannel",
                ProxyScraperConfig.extractChannelsForPaste("ValidChannel"));
        assertEquals("", ProxyScraperConfig.extractChannelsForPaste("   "));

        // Pruning a single invalid custom channel restores @ProxyMTProto and counts 1 removal
        ProxyScraperConfig.PruneResult singleDead = ProxyScraperConfig.pruneChannelList(
                Collections.singletonList("aaaaa"), Collections.singletonList("aaaaa"));
        assertEquals(1, singleDead.removedCount);
        assertEquals(Collections.singletonList("ProxyMTProto"), singleDead.channels);

        // Pruning dead channel from multi-channel list keeps working channels
        ProxyScraperConfig.PruneResult multiDead = ProxyScraperConfig.pruneChannelList(
                Arrays.asList("ProxyMTProto", "DeadChan", "GoodChan"),
                Collections.singletonList("deadchan"));
        assertEquals(1, multiDead.removedCount);
        assertEquals(Arrays.asList("ProxyMTProto", "GoodChan"), multiDead.channels);

        // Never reports pruning when sole default @ProxyMTProto is the only channel
        ProxyScraperConfig.PruneResult defaultOnly = ProxyScraperConfig.pruneChannelList(
                Collections.singletonList("ProxyMTProto"),
                Collections.singletonList("ProxyMTProto"));
        assertEquals(0, defaultOnly.removedCount);
        assertEquals(Collections.singletonList("ProxyMTProto"), defaultOnly.channels);

        // Permanent vs transient MTProto error classification
        assertTrue(ProxyScraperParser.isPermanentChannelError("USERNAME_NOT_OCCUPIED"));
        assertTrue(ProxyScraperParser.isPermanentChannelError("400 CHANNEL_PRIVATE"));
        assertTrue(ProxyScraperParser.isPermanentChannelError("USERNAME_INVALID"));
        assertEquals(false, ProxyScraperParser.isPermanentChannelError("FLOOD_WAIT_30"));
        assertEquals(false, ProxyScraperParser.isPermanentChannelError("TIMEOUT"));
        assertEquals(false, ProxyScraperParser.isPermanentChannelError(null));
    }

    @Test
    public void isProxyDeadProtectsCurrentCheckingWorkingAndUncheckedProxies() {
        assertTrue(ProxyScraperParser.isProxyDead(false, false, false, 12345L));
        // Never remove currently active proxy
        assertEquals(false, ProxyScraperParser.isProxyDead(true, false, false, 12345L));
        // Never remove while ping check is still in progress
        assertEquals(false, ProxyScraperParser.isProxyDead(false, true, false, 12345L));
        // Never remove working available proxy
        assertEquals(false, ProxyScraperParser.isProxyDead(false, false, true, 12345L));
        // Never remove freshly added unchecked proxy (availableCheckTime == 0)
        assertEquals(false, ProxyScraperParser.isProxyDead(false, false, false, 0L));
    }

    @Test
    public void optionsPeerCacheAndRoundRobinSequentialSelectionWorkCleanly() {
        // Max count & fetch mode sanitization
        assertEquals(10, ProxyScraperConfig.sanitizeMaxCount(10));
        assertEquals(20, ProxyScraperConfig.sanitizeMaxCount(20));
        assertEquals(30, ProxyScraperConfig.sanitizeMaxCount(30));
        assertEquals(50, ProxyScraperConfig.sanitizeMaxCount(50));
        assertEquals(30, ProxyScraperConfig.sanitizeMaxCount(99));
        assertEquals(ProxyScraperConfig.MODE_ROUND_ROBIN, ProxyScraperConfig.sanitizeFetchMode(0));
        assertEquals(ProxyScraperConfig.MODE_SEQUENTIAL, ProxyScraperConfig.sanitizeFetchMode(1));
        assertEquals(ProxyScraperConfig.MODE_ROUND_ROBIN, ProxyScraperConfig.sanitizeFetchMode(42));

        // Persisted peer cache serialization round-trip (including negative 64-bit accessHash)
        Map<String, ProxyScraperConfig.CachedPeer> original = new LinkedHashMap<>();
        original.put("777000:proxymtproto", new ProxyScraperConfig.CachedPeer(1234567890L, -987654321012345L, "ProxyMTProto"));
        original.put("777000:telmtproto", new ProxyScraperConfig.CachedPeer(555444333L, 112233445566L, "TelMTProto"));
        String serialized = ProxyScraperConfig.serializePeerCache(original);
        LinkedHashMap<String, ProxyScraperConfig.CachedPeer> parsed =
                ProxyScraperConfig.parsePeerCache(serialized + ";broken=abc:def;empty=");
        assertEquals(2, parsed.size());
        assertEquals(1234567890L, parsed.get("777000:proxymtproto").channelId);
        assertEquals(-987654321012345L, parsed.get("777000:proxymtproto").accessHash);
        assertEquals("ProxyMTProto", parsed.get("777000:proxymtproto").canonicalUsername);

        // Build 3 channels where channel 1 has 1 existing proxy + 2 fresh, channel 2 shares a dup + 2 fresh, channel 3 has 1 fresh
        ProxyScraper.ScrapedProxy existingP = new ProxyScraper.ScrapedProxy("old.example.com", 443, "aaaaaaaa11111111");
        ProxyScraper.ScrapedProxy c1a = new ProxyScraper.ScrapedProxy("c1a.example.com", 443, "1111111111111111");
        ProxyScraper.ScrapedProxy c1b = new ProxyScraper.ScrapedProxy("c1b.example.com", 443, "2222222222222222");
        ProxyScraper.ScrapedProxy c2dup = new ProxyScraper.ScrapedProxy("c1a.example.com", 443, "1111111111111111");
        ProxyScraper.ScrapedProxy c2a = new ProxyScraper.ScrapedProxy("c2a.example.com", 443, "3333333333333333");
        ProxyScraper.ScrapedProxy c2b = new ProxyScraper.ScrapedProxy("c2b.example.com", 443, "4444444444444444");
        ProxyScraper.ScrapedProxy c3a = new ProxyScraper.ScrapedProxy("c3a.example.com", 443, "5555555555555555");

        List<List<ProxyScraper.ScrapedProxy>> perChannel = Arrays.asList(
                Arrays.asList(existingP, c1a, c1b),
                Arrays.asList(c2dup, c2a, c2b),
                Collections.singletonList(c3a)
        );
        Set<String> existingKeys = new HashSet<>(Collections.singletonList(existingP.dedupKey()));

        // Round-robin: takes 1 fresh from each channel per round (skipping existing & cross-channel dups)
        List<ProxyScraper.ScrapedProxy> rr = ProxyScraperParser.selectProxies(
                perChannel, existingKeys, 4, ProxyScraperConfig.MODE_ROUND_ROBIN);
        assertEquals(4, rr.size());
        assertEquals("c1a.example.com", rr.get(0).server);
        assertEquals("c2a.example.com", rr.get(1).server);
        assertEquals("c3a.example.com", rr.get(2).server);
        assertEquals("c1b.example.com", rr.get(3).server);

        // Sequential: drains channel 1 fresh proxies first, then channel 2
        List<ProxyScraper.ScrapedProxy> seq = ProxyScraperParser.selectProxies(
                perChannel, existingKeys, 4, ProxyScraperConfig.MODE_SEQUENTIAL);
        assertEquals(4, seq.size());
        assertEquals("c1a.example.com", seq.get(0).server);
        assertEquals("c1b.example.com", seq.get(1).server);
        assertEquals("c2a.example.com", seq.get(2).server);
        assertEquals("c2b.example.com", seq.get(3).server);
    }

    @SuppressWarnings("unused")
    private interface ClickViewInt {
        void onItemClick(View view, int position);
    }

    @SuppressWarnings("unused")
    private interface ClickIntViewObf {
        void k(int position, View view);
    }

    @SuppressWarnings("unused")
    private interface LongClickIntViewObf {
        boolean k(int position, View view);
    }

    @SuppressWarnings("unused")
    private interface UnrelatedTwoMethodIface {
        void a(View view, int pos);
        void b(View view, int pos);
    }

    @SuppressWarnings("unused")
    private static final class MockNekogramProxyListActivity {
        public View s0(Context ctx) {
            return null;
        }
        public void F2(boolean notify) {}
    }

    @SuppressWarnings("unused")
    private static final class MockTelegraphProxyListActivity {
        public View createView(Context ctx) {
            return null;
        }
        public void J(boolean notify, boolean checkProxies) {}
    }

    @Test
    public void obfuscatedCreateViewUpdateRowsAndListenerInterfacesResolveCleanly() {
        Method nekoCv = ProxyScraperReflect.resolveCreateViewMethod(MockNekogramProxyListActivity.class);
        assertNotNull(nekoCv);
        assertEquals("s0", nekoCv.getName());

        Method nekoUpd = ProxyScraperReflect.resolveUpdateRowsMethod(MockNekogramProxyListActivity.class);
        assertNotNull(nekoUpd);
        assertEquals("F2", nekoUpd.getName());
        assertEquals(1, nekoUpd.getParameterTypes().length);

        Method tgUpd = ProxyScraperReflect.resolveUpdateRowsMethod(MockTelegraphProxyListActivity.class);
        assertNotNull(tgUpd);
        assertEquals("J", tgUpd.getName());
        assertEquals(2, tgUpd.getParameterTypes().length);

        assertTrue(ProxyScraperReflect.isViewIntListenerInterface(ClickViewInt.class, void.class));
        assertTrue(ProxyScraperReflect.isViewIntListenerInterface(ClickIntViewObf.class, void.class));
        assertFalse(ProxyScraperReflect.isViewIntListenerInterface(ClickIntViewObf.class, boolean.class));
        assertTrue(ProxyScraperReflect.isViewIntListenerInterface(LongClickIntViewObf.class, boolean.class));
        assertFalse(ProxyScraperReflect.isViewIntListenerInterface(LongClickIntViewObf.class, void.class));
        assertFalse(ProxyScraperReflect.isViewIntListenerInterface(UnrelatedTwoMethodIface.class, void.class));
    }

    @Test
    public void softMissPruneRequiresThreeConsecutiveStrikesAndResetsOnSuccess() {
        ProxyScraperConfig.resetSoftMissesForTest();
        try {
            assertFalse(ProxyScraperConfig.recordSoftMissAndShouldPrune("@SoftChan"));
            assertFalse(ProxyScraperConfig.recordSoftMissAndShouldPrune("softchan"));
            assertTrue(ProxyScraperConfig.recordSoftMissAndShouldPrune("https://t.me/SoftChan"));

            // Recovery resets counter cleanly
            assertFalse(ProxyScraperConfig.recordSoftMissAndShouldPrune("SoftChan"));
            assertFalse(ProxyScraperConfig.recordSoftMissAndShouldPrune("SoftChan"));
            ProxyScraperConfig.clearSoftMisses("@softchan");
            assertFalse(ProxyScraperConfig.recordSoftMissAndShouldPrune("SoftChan"));
        } finally {
            ProxyScraperConfig.resetSoftMissesForTest();
        }
    }

    @SuppressWarnings("unused")
    private static final class MockObfuscatedRvAdapter {
        public void a() {}
        public void f() {}
    }

    @Test
    public void resolveRvAdapterNotifyUsesObfuscatedMappingInsteadOfArbitraryVoidMethod() {
        ClientObfuscationData prev = ObfuscationManager.peekCurrent();
        try {
            Map<String, String> methods = new LinkedHashMap<>();
            methods.put("RecyclerView$Adapter#notifyDataSetChanged", "f");
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(null, null, methods, null));

            Method notifyAll = ProxyScraperReflect.resolveRvAdapterNotifyAll(MockObfuscatedRvAdapter.class);
            assertNotNull(notifyAll);
            assertEquals("f", notifyAll.getName());

            // Without mapping, must NOT randomly grab unrelated a()
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(null, null, null, null));
            assertNull(ProxyScraperReflect.resolveRvAdapterNotifyAll(MockObfuscatedRvAdapter.class));
        } finally {
            ObfuscationManager.setCurrentForTest(prev);
        }
    }

    @SuppressWarnings("unused")
    private static final class MockObfuscatedProxyData {
        boolean dangerousSideEffectCalled = false;

        public String a() {
            dangerousSideEffectCalled = true;
            return "not-a-link";
        }

        public String e() {
            return "https://t.me/proxy?server=1.2.3.4&port=443&secret=dd00112233";
        }
    }

    @Test
    public void resolveProxyLinkMethodUsesMappedGetLinkWithoutBlindInvocation() throws Exception {
        ClientObfuscationData prev = ObfuscationManager.peekCurrent();
        try {
            Map<String, String> methods = new LinkedHashMap<>();
            methods.put("ProxyData#getLink", "e");
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(null, null, methods, null));

            MockObfuscatedProxyData data = new MockObfuscatedProxyData();
            Method m = ProxyScraperStore.resolveProxyLinkMethod(MockObfuscatedProxyData.class);
            assertNotNull(m);
            assertEquals("e", m.getName());
            assertEquals("https://t.me/proxy?server=1.2.3.4&port=443&secret=dd00112233", m.invoke(data));
            assertFalse("Must never blindly invoke unrelated zero-arg String methods", data.dangerousSideEffectCalled);

            // Without mapping, returns null cleanly instead of invoking unknown methods
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(null, null, null, null));
            assertNull(ProxyScraperStore.resolveProxyLinkMethod(MockObfuscatedProxyData.class));
            assertFalse(data.dangerousSideEffectCalled);
        } finally {
            ObfuscationManager.setCurrentForTest(prev);
        }
    }

    @SuppressWarnings("unused")
    private static final class MockTelegram1346ProxyListActivity {
        final List<String> localProxyList = new ArrayList<>();
        int useProxyRow;
        int useProxyDetailRow;
        int connectionsHeaderRow;
        int proxyStartRow = -1;
        int proxyEndRow = -1;
        int proxyAddRow;
        int rowCount;

        void updateRows(boolean update, List<String> sharedProxyList) {
            rowCount = 0;
            useProxyRow = rowCount++;
            useProxyDetailRow = rowCount++;
            connectionsHeaderRow = rowCount++;
            if (update) {
                localProxyList.clear();
                localProxyList.addAll(sharedProxyList);
            }
            if (!localProxyList.isEmpty()) {
                proxyStartRow = rowCount;
                rowCount += localProxyList.size();
                proxyEndRow = rowCount;
            } else {
                proxyStartRow = -1;
                proxyEndRow = -1;
            }
            proxyAddRow = rowCount++;
        }
    }

    @Test
    public void updateRowsHookPreservesUpdateArgSoLocalProxyListReloadsAndRowsShiftCleanly() throws Exception {
        Object[] args = new Object[]{Boolean.TRUE};
        assertTrue(ProxyScraper.shouldRenotifyAfterUpdateRows(args));
        // Critical regression guard: args[0] MUST remain TRUE so ProxyListActivity.updateRows(true)
        // copies SharedConfig.proxyList into its local proxyList instead of staying empty.
        assertEquals(Boolean.TRUE, args[0]);
        assertFalse(ProxyScraper.shouldRenotifyAfterUpdateRows(new Object[]{Boolean.FALSE}));
        assertFalse(ProxyScraper.shouldRenotifyAfterUpdateRows(new Object[0]));
        assertFalse(ProxyScraper.shouldRenotifyAfterUpdateRows(null));

        MockTelegram1346ProxyListActivity act = new MockTelegram1346ProxyListActivity();
        List<String> shared = Arrays.asList("p1", "p2", "p3");
        act.updateRows((Boolean) args[0], shared);
        assertEquals(3, act.localProxyList.size());

        List<java.lang.reflect.Field> rowFields = ProxyScraperReflect.resolveRowFields(act.getClass());
        java.lang.reflect.Field useProxyField = act.getClass().getDeclaredField("useProxyRow");
        useProxyField.setAccessible(true);
        ProxyScraper.shiftRowsAfterUseProxy(act, rowFields, useProxyField, act.useProxyRow);

        assertEquals(0, act.useProxyRow);
        assertEquals(3, act.useProxyDetailRow);
        assertEquals(4, act.connectionsHeaderRow);
        assertEquals(5, act.proxyStartRow);
        assertEquals(8, act.proxyEndRow);
        assertEquals(8, act.proxyAddRow);
        assertEquals(9, act.rowCount);
    }

    @Test
    public void percentDecodeHandlesMultiByteUtf8SurrogateEmojiAndPercentEscapes() {
        String input = "\uD83D\uDE80%2F%C4%91\u0103ng%20nh%E1%BA%ADp+\uD83D\uDD11";
        assertEquals("\uD83D\uDE80/đăng nhập+\uD83D\uDD11", ProxyScraperParser.percentDecode(input));
    }

    public static final class DummyProxyInfo {
        final String id;
        DummyProxyInfo(String id) { this.id = id; }
    }

    public static final class AmbiguousSharedConfig {
        public static void setCurrent(DummyProxyInfo p) {}
        public static void deleteReal(DummyProxyInfo p) {}
    }

    public static final class ExteraStyleSharedConfig {
        // ExteraGram / AyuGram moved addProxy and deleteProxy out of SharedConfig
    }

    public static final class FakeProxyController {
        static final FakeProxyController INSTANCE = new FakeProxyController();
        DummyProxyInfo lastAdded;
        DummyProxyInfo lastDeleted;

        public static FakeProxyController getInstance() {
            return INSTANCE;
        }

        public DummyProxyInfo addProxy(DummyProxyInfo p) {
            lastAdded = p;
            return p;
        }

        public void removeProxy(DummyProxyInfo p) {
            // metadata-only sibling method that must not be confused with deleteProxy
        }

        public void deleteProxy(DummyProxyInfo p) {
            lastDeleted = p;
        }
    }

    @Test
    public void resolveProxyOpRefusesAmbiguousStaticMethodsAndDelegatesToProxyController() throws Exception {
        // Ambiguous unmapped SharedConfig (two static (ProxyInfo)->void methods) must fail closed
        ProxyScraperStore.ProxyOp ambiguous = ProxyScraperStore.resolveProxyOp(
                AmbiguousSharedConfig.class, null, "deleteProxy", void.class, DummyProxyInfo.class);
        assertNull("must not blindly pick setCurrentProxy over deleteProxy", ambiguous);

        // ExteraGram/AyuGram layout delegates cleanly to ProxyController.getInstance()
        FakeProxyController.INSTANCE.lastAdded = null;
        FakeProxyController.INSTANCE.lastDeleted = null;

        ProxyScraperStore.ProxyOp addOp = ProxyScraperStore.resolveProxyOp(
                ExteraStyleSharedConfig.class, FakeProxyController.class,
                "addProxy", DummyProxyInfo.class, DummyProxyInfo.class);
        assertNotNull(addOp);
        DummyProxyInfo sample = new DummyProxyInfo("p1");
        assertSame(sample, addOp.invoke(sample));
        assertSame(sample, FakeProxyController.INSTANCE.lastAdded);

        ProxyScraperStore.ProxyOp delOp = ProxyScraperStore.resolveProxyOp(
                ExteraStyleSharedConfig.class, FakeProxyController.class,
                "deleteProxy", void.class, DummyProxyInfo.class);
        assertNotNull(delOp);
        delOp.invoke(sample);
        assertSame(sample, FakeProxyController.INSTANCE.lastDeleted);
    }

    @Test
    public void resolveInjectedPrimaryTextColorUsesNativeThemeColorAndRejectsWhiteOnLight() {
        assertEquals(0xFF1D1B20, ProxyScraper.resolveInjectedPrimaryTextColor(0xFF1D1B20, true, 0xFF222222));
        assertEquals(0xFF222222, ProxyScraper.resolveInjectedPrimaryTextColor(0xFFFFFFFF, true, 0xFF222222));
        assertEquals(0xFFE6E1E5, ProxyScraper.resolveInjectedPrimaryTextColor(0xFFE6E1E5, false, 0xFFFFFFFF));
        assertEquals(0xFFFFFFFF, ProxyScraper.resolveInjectedPrimaryTextColor(0xFF000000, false, 0xFFFFFFFF));
        assertEquals(0xFF222222, ProxyScraper.resolveInjectedPrimaryTextColor(0, true, 0xFF222222));
    }
}
