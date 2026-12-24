package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import android.net.Uri;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class ForwardAsCopyHelperTest {

    @Rule
    public TemporaryFolder tmpFolder = new TemporaryFolder();

    private static final class FakeMessageObject {}

    private static final class FakeAccountInstance {}

    private static final class DummySendMessageParams {
        long monoForumPeer;
    }

    private static final class DummyParamsWithoutMonoForum {
        long payStars;
    }

    private static class FakePhotoSize {
        int size;
    }

    private static final class FakePhotoSizeProgressive extends FakePhotoSize {
        ArrayList<Integer> sizes = new ArrayList<>();
    }

    private static class FakeInputUser {
        long user_id;
        long access_hash;

        FakeInputUser(long userId, long accessHash) {
            this.user_id = userId;
            this.access_hash = accessHash;
        }
    }

    private static final class TL_inputUserSelf {}

    private static final class TL_inputUserEmpty extends FakeInputUser {
        TL_inputUserEmpty() {
            super(0L, 0L);
        }
    }

    private static final class FakePeer {
        long user_id;
        long channel_id;
        long chat_id;
    }

    private static final class FakeFwdHeader {
        FakePeer from_id;
        String from_name;
        String post_author;
    }

    private static final class FakeUser {
        String first_name;
        String last_name;
        String username;

        FakeUser(String firstName, String lastName, String username) {
            this.first_name = firstName;
            this.last_name = lastName;
            this.username = username;
        }
    }

    private static final class FakeChat {
        String title;
        String username;

        FakeChat(String title, String username) {
            this.title = title;
            this.username = username;
        }
    }

    private static final class FakeMessagesController {
        FakeUser user;
        FakeChat chat;

        @SuppressWarnings("unused")
        Object getUser(Long id) {
            return id != null && id == 777L ? user : null;
        }

        @SuppressWarnings("unused")
        Object getChat(Long id) {
            return id != null && id == 888L ? chat : null;
        }
    }

    private File writeBytes(String name, byte[] data) throws Exception {
        File f = tmpFolder.newFile(name);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data);
        }
        return f;
    }

    @Test
    public void shouldAssignTopicReplySetsBothReplyToMsgAndReplyToTopMsgOnly() {
        assertTrue(ForwardSendBridge.shouldAssignTopicReply(0));
        assertTrue(ForwardSendBridge.shouldAssignTopicReply(1));
        assertFalse(ForwardSendBridge.shouldAssignTopicReply(2));
        assertFalse(ForwardSendBridge.shouldAssignTopicReply(3));
        assertFalse(ForwardSendBridge.shouldAssignTopicReply(-1));
    }

    @Test
    public void extractReplyToTopMsgMatchesMessageObjectStrictly() {
        assertNull(ForwardAsCopyHelper.extractReplyToTopMsg(null));

        FakeMessageObject topicMsg = new FakeMessageObject();
        Object[] args12 = new Object[]{
                new ArrayList<>(), -100123L, false, false, true, 0, 0, topicMsg, 0, 0L, -100999L, null
        };
        assertSame(topicMsg, ForwardAsCopyHelper.extractReplyToTopMsg(args12));

        Object[] args9 = new Object[]{
                new ArrayList<>(), -100123L, false, false, true, 0, topicMsg, 0, 0L
        };
        assertSame(topicMsg, ForwardAsCopyHelper.extractReplyToTopMsg(args9));

        Object[] nonMsgAt7 = new Object[]{
                new ArrayList<>(), -100123L, false, false, true, 0, 0, Boolean.TRUE, 0, 0L, 0L, new Object()
        };
        assertNull(ForwardAsCopyHelper.extractReplyToTopMsg(nonMsgAt7));

        Object[] intLongAt7 = new Object[]{
                new ArrayList<>(), -100123L, false, false, true, 0, 0, 42, 0L
        };
        assertNull(ForwardAsCopyHelper.extractReplyToTopMsg(intLongAt7));
    }

    @Test
    public void extractMonoForumPeerDistinguishesPayStarsAndMonoForumArgs() {
        assertEquals(0L, ForwardAsCopyHelper.extractMonoForumPeer(null));

        Object[] args6 = new Object[]{new ArrayList<>(), -100123L, false, false, true, 0};
        assertEquals(0L, ForwardAsCopyHelper.extractMonoForumPeer(args6));

        Object[] args7 = new Object[]{new ArrayList<>(), -100123L, false, false, true, 0, -200555L};
        assertEquals(-200555L, ForwardAsCopyHelper.extractMonoForumPeer(args7));

        Object[] args9WithPayStars = new Object[]{
                new ArrayList<>(), -100123L, false, false, true, 0, null, 0, 100L
        };
        assertEquals(0L, ForwardAsCopyHelper.extractMonoForumPeer(args9WithPayStars));

        Object[] args12 = new Object[]{
                new ArrayList<>(), -100123L, false, false, true, 0, 0, null, 0, 50L, -300777L, null
        };
        assertEquals(-300777L, ForwardAsCopyHelper.extractMonoForumPeer(args12));

        FakeMessageObject smartTopicMsg = new FakeMessageObject();
        Object[] args13Smart = new Object[]{
                new ArrayList<>(), -100123L, false, false, true, 0, 0, smartTopicMsg, 0, 50L, -400999L, null, new Object()
        };
        assertSame(smartTopicMsg, ForwardAsCopyHelper.extractReplyToTopMsg(args13Smart));
        assertEquals(-400999L, ForwardAsCopyHelper.extractMonoForumPeer(args13Smart));
    }

    @Test
    public void canBypassRestrictedForwardCoversModuleAndNativeAttributionCombinations() {
        assertFalse(ForwardAsCopyHelper.canBypassRestrictedForward(false, false, false));
        assertFalse(ForwardAsCopyHelper.canBypassRestrictedForward(false, false, true));
        assertFalse(ForwardAsCopyHelper.canBypassRestrictedForward(false, true, false));
        assertTrue(ForwardAsCopyHelper.canBypassRestrictedForward(false, true, true));
        assertTrue(ForwardAsCopyHelper.canBypassRestrictedForward(true, false, false));
        assertTrue(ForwardAsCopyHelper.canBypassRestrictedForward(true, true, false));
        assertTrue(ForwardAsCopyHelper.canBypassRestrictedForward(true, true, true));
    }

    @Test
    public void applyMonoForumPeerSetsFieldWhenPresentAndIgnoresZeroOrMissing() {
        DummySendMessageParams params = new DummySendMessageParams();
        ForwardSendBridge.applyMonoForumPeer(params, 0L);
        assertEquals(0L, params.monoForumPeer);

        ForwardSendBridge.applyMonoForumPeer(params, -100888L);
        assertEquals(-100888L, params.monoForumPeer);

        DummyParamsWithoutMonoForum noFieldParams = new DummyParamsWithoutMonoForum();
        ForwardSendBridge.applyMonoForumPeer(noFieldParams, -100888L);
        assertEquals(0L, noFieldParams.payStars);

        ForwardSendBridge.applyMonoForumPeer(null, -100888L);
    }

    @Test
    public void isCompletePhotoFileValidatesJpegPngWebpGifAndExpectedSize() throws Exception {
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(null, 0L));

        byte[] truncatedJpeg = new byte[]{
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01, 0x02, 0x03
        };
        File truncJpegFile = writeBytes("trunc.jpg", truncatedJpeg);
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(truncJpegFile, 0L));

        byte[] completeJpeg = new byte[]{
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 'J', 'F', 'I', 'F', 0x00, 0x01,
                (byte) 0xFF, (byte) 0xD9, 0x00, 0x00
        };
        File okJpegFile = writeBytes("ok.jpg", completeJpeg);
        assertTrue(ForwardAsCopyMediaResolver.isCompletePhotoFile(okJpegFile, completeJpeg.length));
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(okJpegFile, completeJpeg.length + 1));

        File tempJpegFile = writeBytes("partial.jpg.temp", completeJpeg);
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(tempJpegFile, 0L));
        File preloadJpegFile = writeBytes("partial.jpg.preload", completeJpeg);
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(preloadJpegFile, 0L));

        byte[] truncPng = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 1, 2, 3};
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(writeBytes("trunc.png", truncPng), 0L));
        byte[] okPng = new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 'I', 'E', 'N', 'D', 0, 0, 0, 0};
        assertTrue(ForwardAsCopyMediaResolver.isCompletePhotoFile(writeBytes("ok.png", okPng), okPng.length));

        // RIFF header declaring 20 bytes payload -> total file must be >= 28 bytes
        byte[] truncWebp = new byte[]{'R', 'I', 'F', 'F', 20, 0, 0, 0, 'W', 'E', 'B', 'P', 0, 0, 0, 0};
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(writeBytes("trunc.webp", truncWebp), 0L));
        byte[] okWebp = new byte[28];
        System.arraycopy(truncWebp, 0, okWebp, 0, truncWebp.length);
        assertTrue(ForwardAsCopyMediaResolver.isCompletePhotoFile(writeBytes("ok.webp", okWebp), 28L));

        byte[] truncGif = new byte[]{'G', 'I', 'F', '8', '9', 'a', 1, 0, 1, 0, 0, 0, 0};
        assertFalse(ForwardAsCopyMediaResolver.isCompletePhotoFile(writeBytes("trunc.gif", truncGif), 0L));
        byte[] okGif = new byte[]{'G', 'I', 'F', '8', '9', 'a', 1, 0, 1, 0, 0, 0, 0x3B};
        assertTrue(ForwardAsCopyMediaResolver.isCompletePhotoFile(writeBytes("ok.gif", okGif), okGif.length));
    }

    @Test
    public void isCompleteDocumentFileChecksTempSuffixAndExpectedSize() throws Exception {
        byte[] data = new byte[128];
        File okDoc = writeBytes("doc.pdf", data);
        assertTrue(ForwardAsCopyMediaResolver.isCompleteDocumentFile(okDoc, 128L));
        assertTrue(ForwardAsCopyMediaResolver.isCompleteDocumentFile(okDoc, 0L));
        assertFalse(ForwardAsCopyMediaResolver.isCompleteDocumentFile(okDoc, 129L));
        assertFalse(ForwardAsCopyMediaResolver.isCompleteDocumentFile(writeBytes("doc.pdf.temp", data), 0L));
        assertFalse(ForwardAsCopyMediaResolver.isCompleteDocumentFile(writeBytes("doc.pdf.preload", data), 0L));
        assertFalse(ForwardAsCopyMediaResolver.isCompleteDocumentFile(writeBytes("doc.pdf.part", data), 0L));
        assertFalse(ForwardAsCopyMediaResolver.isCompleteDocumentFile(writeBytes("empty.pdf", new byte[0]), 0L));
    }

    @Test
    public void getExpectedPhotoSizeBytesPrefersProgressiveFinalSize() {
        FakePhotoSize plain = new FakePhotoSize();
        plain.size = 45_000;
        assertEquals(45_000L, ForwardAsCopyMediaResolver.getExpectedPhotoSizeBytes(plain));

        FakePhotoSizeProgressive prog = new FakePhotoSizeProgressive();
        prog.size = 12_000;
        prog.sizes.addAll(Arrays.asList(4_000, 18_000, 96_500));
        assertEquals(96_500L, ForwardAsCopyMediaResolver.getExpectedPhotoSizeBytes(prog));

        assertEquals(0L, ForwardAsCopyMediaResolver.getExpectedPhotoSizeBytes(null));
    }

    @Test
    public void buildPrepareSendingPhotoArgsPopulatesOriginalPathAndScheduleAcrossVariants() {
        FakeAccountInstance acc = new FakeAccountInstance();
        FakeMessageObject topic = new FakeMessageObject();
        ArrayList<Object> ents = new ArrayList<>();

        // Official Telegram 13.4.5 (23 args, 2 ints: ttl, scheduleDate)
        Class<?>[] tg1345 = new Class<?>[]{
                FakeAccountInstance.class, String.class, String.class, Uri.class, long.class,
                FakeMessageObject.class, FakeMessageObject.class, Object.class,
                ArrayList.class, ArrayList.class, Object.class,
                int.class, FakeMessageObject.class, Object.class,
                boolean.class, int.class, boolean.class, CharSequence.class,
                Object.class, long.class, long.class, long.class, Object.class
        };
        Object[] argsTg = ForwardSendBridge.buildPrepareSendingPhotoArgs(
                tg1345, acc, "/cache/img.jpg", -100123L, topic, -100777L, "cap", ents, true, 1700000, 3600);
        assertSame(acc, argsTg[0]);
        assertEquals("/cache/img.jpg", argsTg[1]);
        assertEquals("/cache/img.jpg", argsTg[2]);
        assertEquals(-100123L, argsTg[4]);
        assertSame(topic, argsTg[5]);
        assertSame(topic, argsTg[6]);
        assertSame(ents, argsTg[8]);
        assertNull(argsTg[9]);
        assertEquals(0, argsTg[11]); // ttl
        assertNull(argsTg[12]); // 3rd MessageObject must NOT get topic
        assertEquals(Boolean.TRUE, argsTg[14]); // notify
        assertEquals(1700000, argsTg[15]); // scheduleDate
        assertEquals(Boolean.FALSE, argsTg[16]); // forceDocument
        assertEquals("cap", argsTg[17]);
        assertEquals(0L, argsTg[19]); // effectId
        assertEquals(0L, argsTg[20]); // payStars
        assertEquals(-100777L, argsTg[21]); // monoForumPeer

        // Fork variant with 4 ints (ttl, scheduleDate, scheduleRepeat, quickReply)
        Class<?>[] forkVariant = new Class<?>[]{
                FakeAccountInstance.class, String.class, String.class, Uri.class, long.class,
                FakeMessageObject.class, FakeMessageObject.class, Object.class, Object.class,
                ArrayList.class, ArrayList.class, Object.class,
                int.class, FakeMessageObject.class, Object.class,
                boolean.class, int.class, int.class, int.class, boolean.class, CharSequence.class,
                Object.class, long.class, long.class, long.class, Object.class
        };
        Object[] argsFork = ForwardSendBridge.buildPrepareSendingPhotoArgs(
                forkVariant, acc, "/cache/img2.jpg", 42L, topic, -555L, "hello", ents, false, 999, 7200);
        assertEquals("/cache/img2.jpg", argsFork[1]);
        assertEquals("/cache/img2.jpg", argsFork[2]);
        assertEquals(Boolean.FALSE, argsFork[15]); // notify
        assertEquals(999, argsFork[16]); // scheduleDate
        assertEquals(7200, argsFork[17]); // scheduleRepeat
        assertEquals(0, argsFork[18]); // quickReply
        assertEquals("hello", argsFork[20]);
        assertEquals(-555L, argsFork[24]); // monoForumPeer
    }

    @Test
    public void unsupportedMediaWithoutFallbackTextReportsSendFailed() {
        assertEquals(
                ForwardAsCopyHelper.RESULT_SEND_FAILED,
                ForwardAsCopySender.classifyUnsupportedFallbackResult(true, false));
        assertEquals(
                ForwardAsCopyHelper.RESULT_OK,
                ForwardAsCopySender.classifyUnsupportedFallbackResult(true, true));
        assertEquals(
                ForwardAsCopyHelper.RESULT_OK,
                ForwardAsCopySender.classifyUnsupportedFallbackResult(false, false));
    }

    @Test
    public void isValidInputUserRejectsEmptyAndMissingAccessHash() {
        assertFalse(ForwardAsCopyAttribution.isValidInputUser(null));
        assertTrue(ForwardAsCopyAttribution.isValidInputUser(new TL_inputUserSelf()));
        assertFalse(ForwardAsCopyAttribution.isValidInputUser(new TL_inputUserEmpty()));
        assertFalse(ForwardAsCopyAttribution.isValidInputUser(new FakeInputUser(12345L, 0L)));
        assertFalse(ForwardAsCopyAttribution.isValidInputUser(new FakeInputUser(0L, 98765L)));
        assertTrue(ForwardAsCopyAttribution.isValidInputUser(new FakeInputUser(12345L, 98765L)));
    }

    @Test
    public void resolveForwardedSenderHandlesUserChannelAndHiddenFromName() {
        assertNull(ForwardAsCopyAttribution.resolveForwardedSender(null, null));

        FakeMessagesController mc = new FakeMessagesController();
        FakeUser alice = new FakeUser("Alice", "Smith", "alice_pub");
        FakeChat news = new FakeChat("Daily News", "dailynews");
        mc.user = alice;
        mc.chat = news;

        // 1. Hidden-account forward (from_name only, no from_id) -> plain name, no broken user link
        FakeFwdHeader hidden = new FakeFwdHeader();
        hidden.from_name = "  Hidden Author  ";
        ForwardAsCopyAttribution.ResolvedSender hiddenRes = ForwardAsCopyAttribution.resolveForwardedSender(mc, hidden);
        assertNotNull(hiddenRes);
        assertEquals("Hidden Author", hiddenRes.name);
        assertNull(hiddenRes.url);
        assertNull(hiddenRes.user);

        // 2. Forwarded from a user peer
        FakeFwdHeader fromUser = new FakeFwdHeader();
        fromUser.from_id = new FakePeer();
        fromUser.from_id.user_id = 777L;
        ForwardAsCopyAttribution.ResolvedSender userRes = ForwardAsCopyAttribution.resolveForwardedSender(mc, fromUser);
        assertNotNull(userRes);
        assertEquals("Alice Smith", userRes.name);
        assertEquals("https://t.me/alice_pub", userRes.url);
        assertSame(alice, userRes.user);

        // 3. Forwarded from a channel peer
        FakeFwdHeader fromChan = new FakeFwdHeader();
        fromChan.from_id = new FakePeer();
        fromChan.from_id.channel_id = 888L;
        ForwardAsCopyAttribution.ResolvedSender chanRes = ForwardAsCopyAttribution.resolveForwardedSender(mc, fromChan);
        assertNotNull(chanRes);
        assertEquals("Daily News", chanRes.name);
        assertEquals("https://t.me/dailynews", chanRes.url);
        assertNull(chanRes.user);

        // 4. Blank from_name yields null so caller falls back cleanly
        FakeFwdHeader blank = new FakeFwdHeader();
        blank.from_name = "   ";
        assertNull(ForwardAsCopyAttribution.resolveForwardedSender(mc, blank));
    }

    // -------------------------------------------------------------------------
    // R8 processForwardFromMyName & PlusForwardHelper resolution tests
    // -------------------------------------------------------------------------

    private static final class UnobfuscatedPlusSendMessagesHelper {
        @SuppressWarnings("unused")
        void processForwardFromMyName(ArrayList<Object> msgs, long peer) {}
    }

    private static final class ObfuscatedPlusSendMessagesHelper {
        @SuppressWarnings("unused")
        static void staticHelper(ArrayList<Object> msgs, long peer) {}

        @SuppressWarnings("unused")
        int sendMessage(ArrayList<Object> msgs, long peer) { return 0; }

        @SuppressWarnings("unused")
        void d0(ArrayList<Object> msgs, long peer) {}
    }

    private static final class OfficialR8SendMessagesHelper {
        @SuppressWarnings("unused")
        int p0(ArrayList<Object> msgs, long peer, boolean a, boolean b, boolean c, int d) { return 0; }

        @SuppressWarnings("unused")
        static void helper(ArrayList<Object> msgs, long peer) {}
    }

    private static final class AmbiguousSendMessagesHelper {
        @SuppressWarnings("unused")
        void a(ArrayList<Object> msgs, long peer) {}

        @SuppressWarnings("unused")
        void b(ArrayList<Object> msgs, long peer) {}
    }

    private static final class ObfuscatedPlusForwardHelper {
        @SuppressWarnings("unused")
        void a(ArrayList<Object> msgs, long peer, boolean notify, int schedule, Object replyTo) {}
    }

    private static final class AmbiguousPlusForwardHelper {
        @SuppressWarnings("unused")
        void a(ArrayList<Object> msgs, long peer, boolean notify, int schedule, Object replyTo) {}

        @SuppressWarnings("unused")
        void b(ArrayList<Object> msgs, long peer, boolean notify, int schedule, Object replyTo) {}
    }

    @Test
    public void resolveProcessForwardFromMyNameHandlesRawMappedR8FallbackAndAmbiguity() {
        assertNull(ForwardAsCopyHelper.resolveProcessForwardFromMyNameMethod(null));

        Method raw = ForwardAsCopyHelper.resolveProcessForwardFromMyNameMethod(
                UnobfuscatedPlusSendMessagesHelper.class);
        assertNotNull(raw);
        assertEquals("processForwardFromMyName", raw.getName());

        Method mapped = ForwardAsCopyHelper.resolveProcessForwardFromMyNameMethod(
                ObfuscatedPlusSendMessagesHelper.class, "d0");
        assertNotNull(mapped);
        assertEquals("d0", mapped.getName());

        // Unmapped R8 fallback: unique non-static void (ArrayList, long) resolves to d0
        Method r8Fallback = ForwardAsCopyHelper.resolveProcessForwardFromMyNameMethod(
                ObfuscatedPlusSendMessagesHelper.class, "processForwardFromMyName");
        assertNotNull(r8Fallback);
        assertEquals("d0", r8Fallback.getName());

        // Official R8 SendMessagesHelper has no 2-arg instance void method -> null
        assertNull(ForwardAsCopyHelper.resolveProcessForwardFromMyNameMethod(
                OfficialR8SendMessagesHelper.class, "processForwardFromMyName"));

        // Ambiguous 2-arg instance void methods without name match -> null (refuses to guess)
        assertNull(ForwardAsCopyHelper.resolveProcessForwardFromMyNameMethod(
                AmbiguousSendMessagesHelper.class, "processForwardFromMyName"));
        // Explicit mapped name disambiguates
        Method disambiguated = ForwardAsCopyHelper.resolveProcessForwardFromMyNameMethod(
                AmbiguousSendMessagesHelper.class, "b");
        assertNotNull(disambiguated);
        assertEquals("b", disambiguated.getName());
    }

    @Test
    public void resolvePlusShareForwardMethodHandlesMappedUniqueFallbackAndAmbiguity() {
        assertNull(ForwardAsCopyHelper.resolvePlusShareForwardMethod(null, "a"));

        Method mapped = ForwardAsCopyHelper.resolvePlusShareForwardMethod(
                ObfuscatedPlusForwardHelper.class, "a");
        assertNotNull(mapped);
        assertEquals("a", mapped.getName());

        Method uniqueFallback = ForwardAsCopyHelper.resolvePlusShareForwardMethod(
                ObfuscatedPlusForwardHelper.class, "processForwardFromMyName");
        assertNotNull(uniqueFallback);
        assertEquals("a", uniqueFallback.getName());

        assertNull(ForwardAsCopyHelper.resolvePlusShareForwardMethod(
                AmbiguousPlusForwardHelper.class, "processForwardFromMyName"));
    }

    // -------------------------------------------------------------------------
    // R8 SendMessageParams album grouping tests (params HashMap + direct fields)
    // -------------------------------------------------------------------------

    private static final class ModernR8SendMessageParams {
        @SuppressWarnings("unused")
        long p;
        HashMap<String, String> y;
    }

    private static final class AmbiguousMapSendMessageParams {
        @SuppressWarnings("unused")
        HashMap<String, String> a;
        @SuppressWarnings("unused")
        HashMap<String, String> b;
    }

    private static final class IncompatibleSendMessageParams {
        @SuppressWarnings("unused")
        long peer;
        @SuppressWarnings("unused")
        boolean notify;
    }

    @Test
    public void albumGroupingWorksOnModernR8ParamsMapMappedAndUnmapped() {
        // 1. Mapped params field ("y")
        ForwardSendBridge.AlbumGroupingBinding mappedBinding =
                ForwardSendBridge.resolveAlbumGroupingBinding(ModernR8SendMessageParams.class, "y");
        assertNotNull(mappedBinding);
        assertTrue(mappedBinding.hasParamsMap());

        // 2. Unmapped R8 fallback (unique HashMap field on SendMessageParams)
        ForwardSendBridge.AlbumGroupingBinding fallbackBinding =
                ForwardSendBridge.resolveAlbumGroupingBinding(ModernR8SendMessageParams.class, "params");
        assertNotNull(fallbackBinding);
        assertTrue(fallbackBinding.hasParamsMap());

        ModernR8SendMessageParams first = new ModernR8SendMessageParams();
        assertTrue(ForwardSendBridge.applyAlbumGrouping(fallbackBinding, first, 987654321L, false));
        assertNotNull(first.y);
        assertEquals("987654321", first.y.get("groupId"));
        assertNull(first.y.get("final"));

        // Existing params entries preserved and final flag set on last item
        ModernR8SendMessageParams last = new ModernR8SendMessageParams();
        last.y = new HashMap<>();
        last.y.put("originalPath", "/tmp/a.jpg");
        assertTrue(ForwardSendBridge.applyAlbumGrouping(fallbackBinding, last, 987654321L, true));
        assertEquals("/tmp/a.jpg", last.y.get("originalPath"));
        assertEquals("987654321", last.y.get("groupId"));
        assertEquals("1", last.y.get("final"));

        // Re-applying with isFinal=false strips stale final marker
        assertTrue(ForwardSendBridge.applyAlbumGrouping(fallbackBinding, last, 987654321L, false));
        assertNull(last.y.get("final"));
    }

    @Test
    public void albumGroupingRejectsZeroGroupIdAmbiguousAndIncompatibleClasses() {
        ForwardSendBridge.AlbumGroupingBinding binding =
                ForwardSendBridge.resolveAlbumGroupingBinding(ModernR8SendMessageParams.class, "y");
        assertNotNull(binding);

        // Zero groupId rejected
        assertFalse(ForwardSendBridge.applyAlbumGrouping(binding, new ModernR8SendMessageParams(), 0L, true));

        // Ambiguous HashMap fields without mapped name -> null
        assertNull(ForwardSendBridge.resolveAlbumGroupingBinding(AmbiguousMapSendMessageParams.class, "params"));

        // Incompatible class -> null
        assertNull(ForwardSendBridge.resolveAlbumGroupingBinding(IncompatibleSendMessageParams.class));
    }

    // -------------------------------------------------------------------------
    // ForwardAsCopyPanelBridge decomposition tests
    // -------------------------------------------------------------------------

    private static final class FakeEnterView {
        boolean forceShowCalled;
        boolean forceShowArg1;
        boolean forceShowArg2;
        boolean hideTopCalled;
        boolean hideTopAnimated;

        @SuppressWarnings("unused")
        void setForceShowSendButton(boolean show, boolean animated) {
            this.forceShowCalled = true;
            this.forceShowArg1 = show;
            this.forceShowArg2 = animated;
        }

        @SuppressWarnings("unused")
        void hideTopView(boolean animated) {
            this.hideTopCalled = true;
            this.hideTopAnimated = animated;
        }
    }

    private static final class FakeChatActivity {
        Object messagePreviewParams;
        byte topViewWasVisible;
        short fieldPanelShown;
        boolean waitingForSendingMessageLoad;
        FakeEnterView chatActivityEnterView = new FakeEnterView();
    }

    private static final class FakeForwardTargetSmh {
        ArrayList<Object> capturedList;
        boolean capturedFromMyName;
        boolean bypassWasActive;

        @SuppressWarnings("unused")
        int sendMessage(ArrayList<Object> list, long peer, boolean fromMyName, boolean hideCaption) {
            this.capturedList = list;
            this.capturedFromMyName = fromMyName;
            this.bypassWasActive = ForwardAsCopyHelper.isBypassInterceptActive();
            return 1;
        }
    }

    @Test
    public void panelBridgeCapturesRestoresAndDismissesChatForwardPanelState() {
        FakeChatActivity chat = new FakeChatActivity();
        Object preview = new Object();
        chat.messagePreviewParams = preview;
        chat.topViewWasVisible = 2;
        chat.fieldPanelShown = 3;

        ForwardAsCopyPanelBridge.ChatForwardPanelSnapshot snap =
                ForwardAsCopyPanelBridge.captureChatPanelSnapshot(chat);
        assertNotNull(snap);

        snap.markWaitingForSending();
        assertTrue(chat.waitingForSendingMessageLoad);

        // Simulate Telegram clearing preview state while picker is open
        chat.messagePreviewParams = null;
        chat.topViewWasVisible = 0;
        chat.fieldPanelShown = 0;

        // User cancels picker -> restorePendingForward puts everything back
        snap.restorePendingForward();
        assertFalse(chat.waitingForSendingMessageLoad);
        assertSame(preview, chat.messagePreviewParams);
        assertEquals((byte) 2, chat.topViewWasVisible);
        assertEquals((short) 3, chat.fieldPanelShown);
        assertTrue(chat.chatActivityEnterView.forceShowCalled);
        assertTrue(chat.chatActivityEnterView.forceShowArg1);
        assertTrue(chat.chatActivityEnterView.forceShowArg2);

        // User confirms send -> dismissTopViewAfterSend clears waiting flag and hides top view
        snap.markWaitingForSending();
        snap.dismissTopViewAfterSend();
        assertFalse(chat.waitingForSendingMessageLoad);
        assertTrue(chat.chatActivityEnterView.hideTopCalled);
        assertTrue(chat.chatActivityEnterView.hideTopAnimated);
    }

    @Test
    public void panelBridgeInvokeOriginalForwardClonesArgsAndAppliesHideSenderFlag() throws Exception {
        FakeForwardTargetSmh smh = new FakeForwardTargetSmh();
        Method m = FakeForwardTargetSmh.class.getDeclaredMethod(
                "sendMessage", ArrayList.class, long.class, boolean.class, boolean.class);
        ArrayList<Object> originalList = new ArrayList<>();
        originalList.add("orig");
        Object[] savedArgs = new Object[]{originalList, -100555L, Boolean.FALSE, Boolean.TRUE};

        ArrayList<Object> passthrough = new ArrayList<>();
        passthrough.add("pass");
        ForwardAsCopyPanelBridge.invokeOriginalForward(smh, m, savedArgs, passthrough, true);

        assertSame(passthrough, smh.capturedList);
        assertTrue(smh.capturedFromMyName);
        assertTrue(smh.bypassWasActive);
        assertFalse(ForwardAsCopyHelper.isBypassInterceptActive());
        // Saved args must not be mutated
        assertSame(originalList, savedArgs[0]);
        assertEquals(Boolean.FALSE, savedArgs[2]);
    }

    private static final class NoDefaultCtor {
        @SuppressWarnings("unused")
        final int value;

        private NoDefaultCtor(int v) {
            this.value = v;
        }
    }

    @Test
    public void newNoArgInstanceFallsBackToUnsafeAllocationWhenNoDefaultConstructorExists() {
        Object allocated = ForwardSendBridge.newNoArgInstance(NoDefaultCtor.class);
        assertNotNull(allocated);
        assertTrue(allocated instanceof NoDefaultCtor);
        assertNull(ForwardSendBridge.newNoArgInstance(null));
    }

    @SuppressWarnings("unused")
    private static final class FakeBucketMessage {
        int id;
        long grouped_id;
        Object media;

        FakeBucketMessage(int id, long groupedId) {
            this.id = id;
            this.grouped_id = groupedId;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeBucketMessageObject {
        Object messageOwner;

        FakeBucketMessageObject(Object owner) {
            this.messageOwner = owner;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeServerPhoto {
        long id;
        long access_hash;
    }

    @SuppressWarnings("unused")
    private static final class FakeServerDocument {
        long id;
        long access_hash;
    }

    @SuppressWarnings("unused")
    private static final class FakeServerMedia {
        FakeServerPhoto photo;
        FakeServerDocument document;
    }

    @SuppressWarnings("unused")
    private static final class FakeEntityWithFinalDisc {
        private final int r8Disc;
        int offset;
        int length;

        private FakeEntityWithFinalDisc(int r8Disc, int offset, int length) {
            this.r8Disc = r8Disc;
            this.offset = offset;
            this.length = length;
        }
    }

    @Test
    public void albumSortingAttributionArgsBuildingAndEntityCloningWorkEndToEnd() {
        // 1. Multi-item album bucket sorting by message id ascending
        FakeBucketMessageObject m3 = new FakeBucketMessageObject(new FakeBucketMessage(30, 777L));
        FakeBucketMessageObject m1 = new FakeBucketMessageObject(new FakeBucketMessage(10, 777L));
        FakeBucketMessageObject m2 = new FakeBucketMessageObject(new FakeBucketMessage(20, 777L));
        FakeBucketMessageObject solo = new FakeBucketMessageObject(new FakeBucketMessage(15, 0L));

        List<List<Object>> buckets = ForwardAsCopyHelper.buildAlbumBuckets(Arrays.asList(m3, solo, m1, m2));
        assertEquals(2, buckets.size());
        assertEquals(3, buckets.get(0).size());
        assertSame(m1, buckets.get(0).get(0));
        assertSame(m2, buckets.get(0).get(1));
        assertSame(m3, buckets.get(0).get(2));
        assertEquals(1, buckets.get(1).size());
        assertSame(solo, buckets.get(1).get(0));

        // 2. Single-captioned album attribution index
        assertEquals(1, ForwardAsCopySender.chooseAlbumAttributionIndex(Arrays.asList("", "Caption on 2", ""), false));
        assertEquals(0, ForwardAsCopySender.chooseAlbumAttributionIndex(Arrays.asList("First", "Second"), false));
        assertEquals(0, ForwardAsCopySender.chooseAlbumAttributionIndex(Arrays.asList("", "Caption on 2"), true));

        // 3. Server-ref item gating (photo / doc id+access_hash vs empty)
        FakeServerMedia validPhotoMedia = new FakeServerMedia();
        validPhotoMedia.photo = new FakeServerPhoto();
        validPhotoMedia.photo.id = 123L;
        validPhotoMedia.photo.access_hash = 456L;
        FakeBucketMessage photoMsg = new FakeBucketMessage(1, 0L);
        photoMsg.media = validPhotoMedia;
        assertTrue(ForwardAsCopySender.canUseServerAlbumItemRef(new FakeBucketMessageObject(photoMsg)));

        validPhotoMedia.photo.id = 0L;
        assertFalse(ForwardAsCopySender.canUseServerAlbumItemRef(new FakeBucketMessageObject(photoMsg)));

        // 4. Existing photo/doc SendMessageParams arg builders
        Class<?>[] photoPt = new Class<?>[]{
                String.class, String.class, FakeServerPhoto.class, long.class, Object.class, String.class,
                ArrayList.class, boolean.class, boolean.class, boolean.class, boolean.class,
                boolean.class, int.class, int.class
        };
        FakeServerPhoto photoObj = new FakeServerPhoto();
        ArrayList<Object> entities = new ArrayList<>();
        Object[] photoArgs = ForwardSendBridge.buildExistingPhotoArgs(
                photoPt, photoObj, -1001L, null, "cap", "/tmp/p.jpg", entities, "parent", true, 55, 2);
        assertNull(photoArgs[0]);
        assertEquals("cap", photoArgs[1]);
        assertSame(photoObj, photoArgs[2]);
        assertEquals(-1001L, photoArgs[3]);
        assertEquals("parent", photoArgs[4]);
        assertEquals("/tmp/p.jpg", photoArgs[5]);
        assertSame(entities, photoArgs[6]);
        assertEquals(Boolean.TRUE, photoArgs[9]); // notifyBoolIdx = totalBools(5)-3 = 2 -> boolIdx 2 is index 9
        assertEquals(55, photoArgs[12]);
        assertEquals(2, photoArgs[13]);

        Class<?>[] docPt = new Class<?>[]{
                FakeServerDocument.class, long.class, String.class, String.class, ArrayList.class,
                boolean.class, boolean.class, int.class, int.class, Object.class
        };
        FakeServerDocument docObj = new FakeServerDocument();
        Object[] docArgs = ForwardSendBridge.buildExistingDocumentArgs(
                docPt, docObj, -1002L, null, "docCap", "/tmp/d.pdf", entities, "docParent", true, 77, 3);
        assertSame(docObj, docArgs[0]);
        assertEquals(-1002L, docArgs[1]);
        assertEquals("/tmp/d.pdf", docArgs[2]);
        assertEquals("docCap", docArgs[3]);
        assertSame(entities, docArgs[4]);
        assertEquals(Boolean.TRUE, docArgs[5]);
        assertEquals(77, docArgs[7]);
        assertEquals(3, docArgs[8]);
        assertEquals("docParent", docArgs[9]);

        // 5. Entity cloning preserves non-static final R8 discriminator field and clamps shifted span
        FakeEntityWithFinalDisc ent = new FakeEntityWithFinalDisc(99, 2, 10);
        ArrayList<Object> shifted = ForwardAsCopyAttribution.cloneAndShiftEntities(
                new ArrayList<>(Arrays.asList(ent)), 10, 5);
        assertNotNull(shifted);
        assertEquals(1, shifted.size());
        FakeEntityWithFinalDisc cloned = (FakeEntityWithFinalDisc) shifted.get(0);
        assertEquals(99, cloned.r8Disc);
        assertEquals(12, cloned.offset);
        assertEquals(3, cloned.length);
    }

    @Test
    public void deletedFlagsAndVaultMediaLookupHandleExactAndEdgeCases() throws Exception {
        assertFalse(ForwardAsCopyHelper.isDeletedFlags(0));
        assertFalse(ForwardAsCopyHelper.isDeletedFlags(1 << 10));
        assertTrue(ForwardAsCopyHelper.isDeletedFlags(ShowDeletedMessages.FLAG_DELETED));
        assertTrue(ForwardAsCopyHelper.isDeletedFlags(ShowDeletedMessages.FLAG_DELETED | 16));

        File mediaDir = tmpFolder.newFolder("vault_media");
        File emptyVoice = new File(mediaDir, "acc0_-100123_45.ogg");
        assertTrue(emptyVoice.createNewFile());
        assertNull(ForwardAsCopyMediaResolver.findVaultFileInDir(mediaDir, 0, -100123L, 45));

        File decoyOtherMsg = writeNonEmptyFile(mediaDir, "acc0_-100123_145.ogg", 10L);
        File decoyOtherAcc = writeNonEmptyFile(mediaDir, "acc1_-100123_45.ogg", 10L);
        assertNull(ForwardAsCopyMediaResolver.findVaultFileInDir(mediaDir, 0, -100123L, 45));

        File exactOlder = writeNonEmptyFile(mediaDir, "acc0_-100123_45", 1000L);
        File exactNewer = writeNonEmptyFile(mediaDir, "acc0_-100123_45.ogg", 2000L);
        File foundExact = ForwardAsCopyMediaResolver.findVaultFileInDir(mediaDir, 0, -100123L, 45);
        assertNotNull(foundExact);
        assertEquals(exactNewer.getName(), foundExact.getName());

        File foundFallback = ForwardAsCopyMediaResolver.findVaultFileInDir(mediaDir, 0, 0L, 45);
        assertNotNull(foundFallback);
        assertEquals(exactNewer.getName(), foundFallback.getName());

        assertTrue(decoyOtherMsg.exists() && decoyOtherAcc.exists() && exactOlder.exists());
    }

    @Test
    public void classifyLocalMediaKindMapsPhotosVideosVoiceAndDocuments() {
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_NONE,
                ForwardPeerActions.classifyLocalMediaKind(null, ""));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_NONE,
                ForwardPeerActions.classifyLocalMediaKind("   ", "[Photo]"));

        assertEquals(ForwardPeerActions.LOCAL_MEDIA_PHOTO,
                ForwardPeerActions.classifyLocalMediaKind("acc0_-100_1.jpg", ""));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_PHOTO,
                ForwardPeerActions.classifyLocalMediaKind("img.PNG", ""));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_VIDEO,
                ForwardPeerActions.classifyLocalMediaKind("clip.mp4", ""));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_VIDEO,
                ForwardPeerActions.classifyLocalMediaKind("vid.webm", ""));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_VOICE,
                ForwardPeerActions.classifyLocalMediaKind("voice.ogg", ""));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_VOICE,
                ForwardPeerActions.classifyLocalMediaKind("note.opus", ""));

        assertEquals(ForwardPeerActions.LOCAL_MEDIA_PHOTO,
                ForwardPeerActions.classifyLocalMediaKind("acc0_-100_1", "[Photo]"));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_VIDEO,
                ForwardPeerActions.classifyLocalMediaKind("acc0_-100_1", "[Video]"));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_VOICE,
                ForwardPeerActions.classifyLocalMediaKind("acc0_-100_1", "[Voice]"));

        assertEquals(ForwardPeerActions.LOCAL_MEDIA_DOCUMENT,
                ForwardPeerActions.classifyLocalMediaKind("report.pdf", ""));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_DOCUMENT,
                ForwardPeerActions.classifyLocalMediaKind("track.mp3", "[Audio]"));
        assertEquals(ForwardPeerActions.LOCAL_MEDIA_DOCUMENT,
                ForwardPeerActions.classifyLocalMediaKind("anim.gif", "[GIF]"));
    }

    private static final class FakeAlbumTlMessage {
        int id;
        long grouped_id;
        long dialog_id;
    }

    private static final class FakeAlbumMsgObj {
        FakeAlbumTlMessage messageOwner;

        FakeAlbumMsgObj(int id, long groupedId, long dialogId) {
            this.messageOwner = new FakeAlbumTlMessage();
            this.messageOwner.id = id;
            this.messageOwner.grouped_id = groupedId;
            this.messageOwner.dialog_id = dialogId;
        }
    }

    private static final class FakeAlbumChatFragment {
        final List<String> unrelatedStrings = Arrays.asList("a", "b");
        final ArrayList<FakeAlbumMsgObj> messages = new ArrayList<>();
    }

    @Test
    public void pickPreferredDocumentCandidatePrefersCompleteFileOverEarlierPartial() throws Exception {
        File partialSmall = writeBytes("partial_small.bin", new byte[32]);
        File partialLarge = writeBytes("partial_large.bin", new byte[96]);
        File tempSuffix = writeBytes("partial_huge.bin.part", new byte[200]);
        File complete = writeBytes("complete.bin", new byte[128]);

        assertSame(complete, ForwardAsCopyMediaResolver.pickPreferredDocumentCandidate(
                128L, partialSmall, tempSuffix, partialLarge, complete));
        assertSame(partialLarge, ForwardAsCopyMediaResolver.pickPreferredDocumentCandidate(
                128L, partialSmall, tempSuffix, partialLarge));
        assertNull(ForwardAsCopyMediaResolver.pickPreferredDocumentCandidate(128L, tempSuffix, null));
    }

    @Test
    public void albumClassificationAndGroupingHandleVisualPureDocAndLeftoverItems() {
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_VISUAL,
                ForwardAsCopySender.classifyAlbumItemKind(true, false, false, false, false, false));
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_VISUAL,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, false, false, false, true));
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_DOCUMENT,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, false, false, false, false));
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_LEFTOVER,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, false, true, false, false));
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_LEFTOVER,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, false, false, true, true));
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_LEFTOVER,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, true, false, false, false));

        assertFalse(ForwardAsCopySender.shouldGroupVisualAlbum(1));
        assertTrue(ForwardAsCopySender.shouldGroupVisualAlbum(2));
        assertTrue(ForwardAsCopySender.shouldGroupDocumentAlbum(0, 2));
        assertFalse(ForwardAsCopySender.shouldGroupDocumentAlbum(1, 2));
        assertFalse(ForwardAsCopySender.shouldGroupDocumentAlbum(0, 1));
    }

    @Test
    public void collectAlbumFromChatFragmentCollectsSortedSiblingsAndHandlesSingles() {
        FakeAlbumChatFragment frag = new FakeAlbumChatFragment();
        FakeAlbumMsgObj m3 = new FakeAlbumMsgObj(103, 999L, -1001L);
        FakeAlbumMsgObj m1 = new FakeAlbumMsgObj(101, 999L, -1001L);
        FakeAlbumMsgObj m2 = new FakeAlbumMsgObj(102, 999L, -1001L);
        FakeAlbumMsgObj otherGroup = new FakeAlbumMsgObj(104, 888L, -1001L);
        FakeAlbumMsgObj otherDialog = new FakeAlbumMsgObj(105, 999L, -1002L);
        FakeAlbumMsgObj ungrouped = new FakeAlbumMsgObj(106, 0L, -1001L);
        frag.messages.addAll(Arrays.asList(m3, otherGroup, m1, otherDialog, m2, ungrouped));

        List<Object> collected = ForwardPeerActions.collectAlbumFromChatFragment(frag, m2);
        assertEquals(3, collected.size());
        assertSame(m1, collected.get(0));
        assertSame(m2, collected.get(1));
        assertSame(m3, collected.get(2));

        assertEquals(1, ForwardPeerActions.collectAlbumFromChatFragment(frag, ungrouped).size());
        assertEquals(1, ForwardPeerActions.collectAlbumFromChatFragment(null, m2).size());
        assertTrue(ForwardPeerActions.collectAlbumFromChatFragment(frag, null).isEmpty());
    }

    @SuppressWarnings("unused")
    private static final class FakeSpoilerMedia {
        boolean spoiler;
        FakeServerPhoto photo;
        FakeRichDocument document;
    }

    @SuppressWarnings("unused")
    private static final class FakeRichDocument {
        long id;
        long access_hash;
        long size;
        String mime_type;
        ArrayList<Object> attributes = new ArrayList<>();
    }

    @SuppressWarnings("unused")
    private static final class FakeDocumentAttributeFilename {
        String file_name;

        FakeDocumentAttributeFilename(String name) {
            this.file_name = name;
        }
    }

    @SuppressWarnings("unused")
    private static final class DummySpoilerSendMessageParams {
        boolean hasMediaSpoilers;
    }

    @Test
    public void albumAttributionPlacesHeaderOnLastItemForDocumentAndAudioAlbums() {
        assertEquals(2, ForwardAsCopySender.chooseAlbumAttributionIndex(Arrays.asList("", "", ""), false, true));
        assertEquals(2, ForwardAsCopySender.chooseAlbumAttributionIndex(Arrays.asList("a", "b", "c"), false, true));
        assertEquals(1, ForwardAsCopySender.chooseAlbumAttributionIndex(Arrays.asList("", "sole", ""), false, true));
        assertEquals(2, ForwardAsCopySender.chooseAlbumAttributionIndex(Arrays.asList("", "sole", ""), true, true));

        // Document album detection via real media shapes
        FakeBucketMessageObject pdf1 = makeDocMsg(1, "application/pdf", "a.pdf");
        FakeBucketMessageObject pdf2 = makeDocMsg(2, "application/pdf", "b.pdf");
        FakeBucketMessageObject mp3a = makeDocMsg(3, "audio/mpeg", "track1.mp3");
        FakeBucketMessageObject mp3b = makeDocMsg(4, "audio/mpeg", "track2.mp3");
        FakeBucketMessageObject vid1 = makeDocMsg(5, "video/mp4", "clip1.mp4");
        FakeBucketMessageObject vid2 = makeDocMsg(6, "video/mp4", "clip2.mp4");

        assertTrue(ForwardAsCopySender.isDocumentOrAudioAlbum(Arrays.asList(pdf1, pdf2)));
        assertTrue(ForwardAsCopySender.isDocumentOrAudioAlbum(Arrays.asList(mp3a, mp3b)));
        assertFalse(ForwardAsCopySender.isDocumentOrAudioAlbum(Arrays.asList(vid1, vid2)));
        assertFalse(ForwardAsCopySender.isDocumentOrAudioAlbum(Arrays.asList(pdf1)));

        FakeServerMedia photoMedia = new FakeServerMedia();
        photoMedia.photo = new FakeServerPhoto();
        photoMedia.photo.id = 99L;
        FakeBucketMessage pm = new FakeBucketMessage(7, 1L);
        pm.media = photoMedia;
        assertFalse(ForwardAsCopySender.isDocumentOrAudioAlbum(Arrays.asList(new FakeBucketMessageObject(pm), pdf1)));
    }

    @Test
    public void chunkAlbumItemsSplitsAtTenAndPreservesExactOrder() {
        assertTrue(ForwardAsCopySender.chunkAlbumItems(null, 10).isEmpty());
        assertTrue(ForwardAsCopySender.chunkAlbumItems(new ArrayList<>(), 10).isEmpty());

        List<Integer> ten = new ArrayList<>();
        for (int i = 1; i <= 10; i++) ten.add(i);
        List<List<Integer>> tenChunks = ForwardAsCopySender.chunkAlbumItems(ten, 10);
        assertEquals(1, tenChunks.size());
        assertEquals(ten, tenChunks.get(0));

        List<Integer> eleven = new ArrayList<>();
        for (int i = 1; i <= 11; i++) eleven.add(i);
        List<List<Integer>> elevenChunks = ForwardAsCopySender.chunkAlbumItems(eleven, 10);
        assertEquals(2, elevenChunks.size());
        assertEquals(10, elevenChunks.get(0).size());
        assertEquals(1, elevenChunks.get(1).size());
        assertEquals(Integer.valueOf(11), elevenChunks.get(1).get(0));

        List<Integer> twentyFive = new ArrayList<>();
        for (int i = 1; i <= 25; i++) twentyFive.add(i);
        List<List<Integer>> bigChunks = ForwardAsCopySender.chunkAlbumItems(twentyFive, 10);
        assertEquals(3, bigChunks.size());
        assertEquals(10, bigChunks.get(0).size());
        assertEquals(10, bigChunks.get(1).size());
        assertEquals(5, bigChunks.get(2).size());
        List<Integer> flattened = new ArrayList<>();
        for (List<Integer> c : bigChunks) flattened.addAll(c);
        assertEquals(twentyFive, flattened);
    }

    @Test
    public void albumClassificationSeparatesAudioAlbumsFromDocumentsAndVisuals() {
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_AUDIO,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, false, false, false, false, true));
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_LEFTOVER,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, false, true, false, false, true));
        assertEquals(ForwardAsCopySender.ALBUM_ITEM_DOCUMENT,
                ForwardAsCopySender.classifyAlbumItemKind(false, true, false, false, false, false, false));
        assertTrue(ForwardAsCopySender.shouldGroupAudioAlbum(0, 2));
        assertFalse(ForwardAsCopySender.shouldGroupAudioAlbum(1, 2));
        assertFalse(ForwardAsCopySender.shouldGroupAudioAlbum(0, 1));
    }

    @Test
    public void spoilerPreservationAndOriginalFilenameExtractionWorkCleanly() {
        FakeSpoilerMedia media = new FakeSpoilerMedia();
        assertFalse(ForwardAsCopyMediaResolver.hasMediaSpoiler(media));
        media.spoiler = true;
        assertTrue(ForwardAsCopyMediaResolver.hasMediaSpoiler(media));
        assertFalse(ForwardAsCopyMediaResolver.hasMediaSpoiler(null));

        DummySpoilerSendMessageParams params = new DummySpoilerSendMessageParams();
        ForwardSendBridge.applyMediaSpoiler(params, false);
        assertFalse(params.hasMediaSpoilers);
        ForwardSendBridge.applyMediaSpoiler(params, true);
        assertTrue(params.hasMediaSpoilers);

        assertEquals("report.pdf", ForwardAsCopyMediaResolver.sanitizeFileName("report.pdf"));
        assertEquals("My Doc.pdf", ForwardAsCopyMediaResolver.sanitizeFileName("  dir/sub/My Doc.pdf  "));
        assertEquals("song.mp3", ForwardAsCopyMediaResolver.sanitizeFileName("C:\\music\\song.mp3"));
        assertNull(ForwardAsCopyMediaResolver.sanitizeFileName(".."));
        assertNull(ForwardAsCopyMediaResolver.sanitizeFileName("."));
        assertNull(ForwardAsCopyMediaResolver.sanitizeFileName("   "));
        assertNull(ForwardAsCopyMediaResolver.sanitizeFileName(null));

        FakeRichDocument doc = new FakeRichDocument();
        doc.id = 10L;
        doc.size = 512L;
        doc.mime_type = "application/pdf";
        doc.attributes.add(new FakeDocumentAttributeFilename("/tmp/Q4 Report.pdf"));
        assertEquals("Q4 Report.pdf", ForwardAsCopyMediaResolver.extractOriginalDocumentFileName(doc));
    }

    @Test
    public void forwardOptionsWithHelpersAreImmutableAndReturnSameWhenUnchanged() {
        ForwardAttributionFormatter.Config cfg1 = new ForwardAttributionFormatter.Config(
                true, true, false, false, false, false, false, 0, 0, 0, 0);
        ForwardAttributionFormatter.Config cfg2 = cfg1.withServerFastForward(true);
        ForwardOptions opts = new ForwardOptions(
                "smh", 1, -100123L, false, true, false, 1700, 3600, "topic", -999L, true, false, cfg1);

        assertSame(opts, opts.withAllowServerMediaRef(true));
        assertSame(opts, opts.withAllowFallbackPhotoSize(false));
        assertSame(opts, opts.withAttrConfig(cfg1));
        assertSame(opts, opts.withDelivery(true, false));

        ForwardOptions noRef = opts.withAllowServerMediaRef(false);
        assertFalse(noRef.allowServerMediaRef);
        assertTrue(opts.allowServerMediaRef);
        assertEquals(-100123L, noRef.peer);
        assertEquals(-999L, noRef.monoForumPeer);

        ForwardOptions updated = opts.withDelivery(false, true).withAttrConfig(cfg2);
        assertFalse(updated.allowServerMediaRef);
        assertTrue(updated.allowFallbackPhotoSize);
        assertSame(cfg2, updated.attrConfig);
    }

    @SuppressWarnings("unused")
    private static final class FakeOfficialImageLoader {
        static FakePhotoSize X(
                FakePhotoSize reuse,
                android.graphics.Bitmap bmp,
                android.graphics.Bitmap.CompressFormat format,
                float maxW,
                float maxH,
                int quality,
                boolean cache,
                int width,
                int height,
                boolean isWallpaper) {
            return null;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeForkImageLoader {
        static FakePhotoSize scaleAndSaveImage(
                FakePhotoSize reuse,
                android.graphics.Bitmap bmp,
                android.graphics.Bitmap.CompressFormat format,
                boolean isAvatar,
                float maxW,
                float maxH,
                int quality,
                boolean cache,
                int width,
                int height,
                boolean isWallpaper) {
            return null;
        }
    }

    @Test
    public void videoForwardHelpersNormalizeDimensionsBuildScaleArgsAndDetectVideoAlbums() {
        org.junit.Assert.assertArrayEquals(new int[]{1280, 720}, ForwardSendBridge.normalizeVideoDimensions(1280, 720, 0));
        org.junit.Assert.assertArrayEquals(new int[]{720, 1280}, ForwardSendBridge.normalizeVideoDimensions(1280, 720, 90));
        org.junit.Assert.assertArrayEquals(new int[]{1280, 720}, ForwardSendBridge.normalizeVideoDimensions(1280, 720, 180));
        org.junit.Assert.assertArrayEquals(new int[]{720, 1280}, ForwardSendBridge.normalizeVideoDimensions(1280, 720, 270));
        org.junit.Assert.assertArrayEquals(new int[]{720, 1280}, ForwardSendBridge.normalizeVideoDimensions(1280, 720, -90));

        Method officialM = ForwardSendBridge.findScaleAndSaveImageMethod(FakeOfficialImageLoader.class, FakePhotoSize.class);
        assertNotNull(officialM);
        assertEquals(10, officialM.getParameterTypes().length);
        Object[] args10 = ForwardSendBridge.buildScaleAndSaveImageArgs(officialM.getParameterTypes(), null, 320);
        assertNotNull(args10);
        assertEquals(10, args10.length);
        assertEquals(android.graphics.Bitmap.CompressFormat.JPEG, args10[2]);
        assertEquals(320f, (Float) args10[3], 0.001f);
        assertEquals(320f, (Float) args10[4], 0.001f);
        assertEquals(80, args10[5]);
        assertEquals(Boolean.FALSE, args10[6]);
        assertEquals(Boolean.FALSE, args10[9]);

        Method forkM = ForwardSendBridge.findScaleAndSaveImageMethod(FakeForkImageLoader.class, FakePhotoSize.class);
        assertNotNull(forkM);
        assertEquals(11, forkM.getParameterTypes().length);
        Object[] args11 = ForwardSendBridge.buildScaleAndSaveImageArgs(forkM.getParameterTypes(), null, 90);
        assertNotNull(args11);
        assertEquals(11, args11.length);
        assertEquals(android.graphics.Bitmap.CompressFormat.JPEG, args11[2]);
        assertEquals(Boolean.FALSE, args11[3]);
        assertEquals(90f, (Float) args11[4], 0.001f);
        assertEquals(90f, (Float) args11[5], 0.001f);
        assertEquals(55, args11[6]);
        assertEquals(Boolean.FALSE, args11[10]);

        assertTrue(ForwardAsCopySender.isAllVideoAlbumChunk(false, Arrays.asList(Boolean.TRUE, Boolean.TRUE)));
        assertFalse(ForwardAsCopySender.isAllVideoAlbumChunk(true, Arrays.asList(Boolean.TRUE, Boolean.TRUE)));
        assertFalse(ForwardAsCopySender.isAllVideoAlbumChunk(false, Arrays.asList(Boolean.TRUE)));
        assertFalse(ForwardAsCopySender.isAllVideoAlbumChunk(false, Arrays.asList(Boolean.TRUE, Boolean.FALSE)));
        assertFalse(ForwardAsCopySender.isAllVideoAlbumChunk(false, null));
    }

    private static FakeBucketMessageObject makeDocMsg(int id, String mime, String fileName) {
        FakeRichDocument doc = new FakeRichDocument();
        doc.id = 100L + id;
        doc.access_hash = 200L + id;
        doc.size = 1024L;
        doc.mime_type = mime;
        doc.attributes.add(new FakeDocumentAttributeFilename(fileName));
        FakeSpoilerMedia media = new FakeSpoilerMedia();
        media.document = doc;
        FakeBucketMessage msg = new FakeBucketMessage(id, 555L);
        msg.media = media;
        return new FakeBucketMessageObject(msg);
    }

    private static File writeNonEmptyFile(File dir, String name, long modifiedMs) throws Exception {
        File f = new File(dir, name);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(new byte[]{1, 2, 3, 4});
        }
        assertTrue(f.setLastModified(modifiedMs));
        return f;
    }
}
