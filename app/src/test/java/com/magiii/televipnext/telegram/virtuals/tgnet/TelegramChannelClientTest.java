package com.magiii.televipnext.telegram.virtuals.tgnet;

import com.magiii.televipnext.telegram.virtuals.tgnet.TelegramChannelClient.JoinOutcome;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TelegramChannelClientTest {

    @Test
    public void normalizeUsernameHandlesAtLinksAndRejectsInvalidOrInviteLinks() {
        assertEquals("televipnext", TelegramChannelClient.normalizeUsername("televipnext"));
        assertEquals("televipnext", TelegramChannelClient.normalizeUsername("  @TeleVipNext  "));
        assertEquals("televipnext", TelegramChannelClient.normalizeUsername("https://t.me/TeleVipNext"));
        assertEquals("televipnext", TelegramChannelClient.normalizeUsername("http://t.me/televipnext/123"));
        assertEquals("televipnext", TelegramChannelClient.normalizeUsername("t.me/televipnext?start=1"));
        assertEquals("televipnext", TelegramChannelClient.normalizeUsername("telegram.me/televipnext"));
        assertEquals("televipnext", TelegramChannelClient.normalizeUsername("tg://resolve?domain=TeleVipNext&post=5"));
        assertEquals("news", TelegramChannelClient.normalizeUsername("@news"));

        assertNull(TelegramChannelClient.normalizeUsername(null));
        assertNull(TelegramChannelClient.normalizeUsername(""));
        assertNull(TelegramChannelClient.normalizeUsername("   "));
        assertNull(TelegramChannelClient.normalizeUsername("abc"));
        assertNull(TelegramChannelClient.normalizeUsername("https://t.me/+abcdef123456"));
        assertNull(TelegramChannelClient.normalizeUsername("https://t.me/joinchat/abcdef123456"));
        assertNull(TelegramChannelClient.normalizeUsername("1invalidstart"));
        assertNull(TelegramChannelClient.normalizeUsername("bad-name"));
    }

    @Test
    public void isChatMemberClassifiesCreatorMemberLeftAndKickedCorrectly() {
        assertTrue(TelegramChannelClient.isChatMember(false, false, false));
        assertTrue(TelegramChannelClient.isChatMember(true, false, false));
        assertTrue(TelegramChannelClient.isChatMember(true, true, false));
        assertFalse(TelegramChannelClient.isChatMember(false, true, false));
        assertFalse(TelegramChannelClient.isChatMember(false, false, true));
        assertFalse(TelegramChannelClient.isChatMember(false, true, true));
    }

    @Test
    public void isAlreadyParticipantErrorMatchesCaseInsensitively() {
        assertTrue(TelegramChannelClient.isAlreadyParticipantError("USER_ALREADY_PARTICIPANT"));
        assertTrue(TelegramChannelClient.isAlreadyParticipantError("400 user_already_participant"));
        assertFalse(TelegramChannelClient.isAlreadyParticipantError("CHANNELS_TOO_MUCH"));
        assertFalse(TelegramChannelClient.isAlreadyParticipantError(""));
        assertFalse(TelegramChannelClient.isAlreadyParticipantError(null));
    }

    @Test
    public void classifyJoinErrorDistinguishesJoinedPermanentAndTransientFailures() {
        assertEquals(JoinOutcome.JOINED, TelegramChannelClient.classifyJoinError("USER_ALREADY_PARTICIPANT"));
        assertEquals(JoinOutcome.JOINED, TelegramChannelClient.classifyJoinError("400 user_already_participant"));

        assertEquals(JoinOutcome.FAILED_PERMANENT, TelegramChannelClient.classifyJoinError("CHANNELS_TOO_MUCH"));
        assertEquals(JoinOutcome.FAILED_PERMANENT, TelegramChannelClient.classifyJoinError("CHANNEL_PRIVATE"));
        assertEquals(JoinOutcome.FAILED_PERMANENT, TelegramChannelClient.classifyJoinError("USER_BANNED_IN_CHANNEL"));
        assertEquals(JoinOutcome.FAILED_PERMANENT, TelegramChannelClient.classifyJoinError("USERNAME_NOT_OCCUPIED"));

        assertEquals(JoinOutcome.FAILED_TRANSIENT, TelegramChannelClient.classifyJoinError("FLOOD_WAIT_30"));
        assertEquals(JoinOutcome.FAILED_TRANSIENT, TelegramChannelClient.classifyJoinError("TIMEOUT"));
        assertEquals(JoinOutcome.FAILED_TRANSIENT, TelegramChannelClient.classifyJoinError("NETWORK_ERROR"));
        assertEquals(JoinOutcome.FAILED_TRANSIENT, TelegramChannelClient.classifyJoinError("503 Service Unavailable"));
        assertEquals(JoinOutcome.FAILED_TRANSIENT, TelegramChannelClient.classifyJoinError(""));
        assertEquals(JoinOutcome.FAILED_TRANSIENT, TelegramChannelClient.classifyJoinError(null));
    }

    private interface FakeRequestDelegate {
        void run(Object response, Object error);
    }

    @Test
    public void requestDelegateProxyHandlesObjectMethodsWithoutNpe() {
        AtomicBoolean called = new AtomicBoolean(false);
        AtomicReference<Object> gotResp = new AtomicReference<>();
        Object proxy = RequestDelegate.createProxy(
                FakeRequestDelegate.class,
                Object.class,
                (resp, err) -> {
                    called.set(true);
                    gotResp.set(resp);
                });
        assertNotNull(proxy);

        // Object.class methods must never unbox null from InvocationHandler
        assertTrue(proxy.equals(proxy));
        assertFalse(proxy.equals(null));
        assertFalse(proxy.equals("other"));
        int hc = proxy.hashCode();
        assertEquals(System.identityHashCode(proxy), hc);
        assertNotNull(proxy.toString());
        assertFalse(called.get());

        ((FakeRequestDelegate) proxy).run("hello", null);
        assertTrue(called.get());
        assertEquals("hello", gotResp.get());
    }

    private static final class FakeChat {}

    private static final class UnobfuscatedMessagesController {
        @SuppressWarnings("unused")
        boolean putChat(FakeChat chat, boolean fromCache) {
            return true;
        }

        @SuppressWarnings("unused")
        boolean other(FakeChat chat, boolean fromCache) {
            return false;
        }
    }

    private static final class ObfuscatedMessagesController {
        @SuppressWarnings("unused")
        boolean a(FakeChat chat, boolean fromCache) {
            return true;
        }
    }

    private static final class AmbiguousMessagesController {
        @SuppressWarnings("unused")
        boolean a(FakeChat chat, boolean fromCache) {
            return true;
        }

        @SuppressWarnings("unused")
        boolean b(FakeChat chat, boolean fromCache) {
            return false;
        }
    }

    @Test
    public void findPutChatMethodResolvesNamedAndUniqueObfuscatedSignatures() {
        java.lang.reflect.Method named = TelegramChannelClient.findPutChatMethod(
                UnobfuscatedMessagesController.class, FakeChat.class);
        assertNotNull(named);
        assertEquals("putChat", named.getName());

        java.lang.reflect.Method obfuscated = TelegramChannelClient.findPutChatMethod(
                ObfuscatedMessagesController.class, FakeChat.class);
        assertNotNull(obfuscated);
        assertEquals("a", obfuscated.getName());

        assertNull(TelegramChannelClient.findPutChatMethod(
                AmbiguousMessagesController.class, FakeChat.class));
        assertNull(TelegramChannelClient.findPutChatMethod(null, FakeChat.class));
    }
}
