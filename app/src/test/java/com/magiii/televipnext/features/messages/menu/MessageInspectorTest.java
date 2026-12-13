package com.magiii.televipnext.features.messages.menu;

import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MessageInspectorTest {

    static class DummyMessage {
        int id = 42;
        String text = "hello";
        long access_hash = 999888777L;
        byte[] file_reference = new byte[]{1, 2, 3, 4};
    }

    @Test
    public void messageInspectorComputesBitrateAndRedactsSecretsByDefault() {
        // 1.2 MB over 10 seconds -> 1_200_000 * 8 / 10_000 = 960 kbps
        assertEquals(960L, MessageInspector.computeBitrateKbps(1_200_000L, 10.0d));
        assertEquals(0L, MessageInspector.computeBitrateKbps(0L, 10.0d));
        assertEquals(0L, MessageInspector.computeBitrateKbps(1000L, 0.0d));

        DummyMessage msg = new DummyMessage();
        String redacted = MessageInspector.serializeObjectToJson(msg, false);
        assertTrue(redacted.contains("\"id\": 42"));
        assertTrue(redacted.contains("[REDACTED]"));
        assertFalse(redacted.contains("999888777"));

        String revealed = MessageInspector.serializeObjectToJson(msg, true);
        assertTrue(revealed.contains("999888777"));
        assertTrue(revealed.contains("<bytes[4]>"));
    }

    @Test
    public void localHiddenMessagesStoreRoundTrips() {
        LocalHiddenMessagesStore.State s = new LocalHiddenMessagesStore.State();
        s.keys.add(LocalHiddenMessagesStore.makeKey(0, -100123L, 55));
        s.keys.add(LocalHiddenMessagesStore.makeKey(0, 777L, 99));
        String json = LocalHiddenMessagesStore.serialize(s);
        LocalHiddenMessagesStore.State restored = LocalHiddenMessagesStore.deserialize(json);
        assertEquals(2, restored.keys.size());
        assertTrue(restored.keys.contains("0:-100123:55"));
    }

    static class FakeTlUser {
        long id = 1L;
        long b = 987654321L;
        long c = 111222333L;
    }

    static class FakeUnrelatedModel {
        long b = 555666777L;
    }

    @Test
    public void messageInspectorRedactsObfuscatedAccessHashOnlyForMatchingTlClass() throws Exception {
        FakeTlUser user = new FakeTlUser();
        FakeUnrelatedModel unrelated = new FakeUnrelatedModel();
        Field userAccessHash = FakeTlUser.class.getDeclaredField("b");
        Field userOtherLong = FakeTlUser.class.getDeclaredField("c");
        Field unrelatedLong = FakeUnrelatedModel.class.getDeclaredField("b");

        assertTrue(MessageInspector.isSensitiveMappedAccessHash(user, userAccessHash, FakeTlUser.class, userAccessHash));
        assertFalse(MessageInspector.isSensitiveMappedAccessHash(user, userOtherLong, FakeTlUser.class, userAccessHash));
        assertFalse(MessageInspector.isSensitiveMappedAccessHash(unrelated, unrelatedLong, FakeTlUser.class, userAccessHash));
        assertFalse(MessageInspector.isSensitiveField(unrelated, unrelatedLong));
    }
}
