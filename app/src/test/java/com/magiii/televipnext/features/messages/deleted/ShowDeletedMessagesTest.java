package com.magiii.televipnext.features.messages.deleted;

import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;
import com.magiii.televipnext.features.messages.edits.EditHistory;
import com.magiii.televipnext.features.vault.VaultBackupCodec;
import com.magiii.televipnext.features.vault.VaultDatabase;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.features.vault.VaultModels;
import com.magiii.televipnext.telegram.virtuals.androidx.LongSparseArray;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.NotificationCenter;
import com.magiii.televipnext.telegram.virtuals.tgnet.NativeByteBuffer;

import org.junit.After;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ShowDeletedMessagesTest {

    @After
    public void clearVaultCaches() {
        VaultDatabase.clearCachesForTest();
    }

    private static class FakeBaseControllerNamed {
        protected final int currentAccount;

        FakeBaseControllerNamed(int acc) {
            this.currentAccount = acc;
        }
    }

    private static final class FakeMessagesStorageNamed extends FakeBaseControllerNamed {
        FakeMessagesStorageNamed(int acc) {
            super(acc);
        }
    }

    private static class FakeBaseControllerObfuscated {
        protected final int a;
        protected final String tag = "storage";

        FakeBaseControllerObfuscated(int acc) {
            this.a = acc;
        }
    }

    private static final class FakeMessagesStorageObfuscated extends FakeBaseControllerObfuscated {
        FakeMessagesStorageObfuscated(int acc) {
            super(acc);
        }
    }

    private static final class FakeNotificationCenterNamed {
        int currentAccount;

        FakeNotificationCenterNamed(int acc) {
            this.currentAccount = acc;
        }
    }

    private static final class FakeNotificationCenterObfuscated {
        static final FakeNotificationCenterObfuscated[] X5 = new FakeNotificationCenterObfuscated[4];
        int someOtherInt = 99;
    }

    private static final class FakeNativeBufferNamed {
        ByteBuffer buffer;
        long address;
    }

    private static final class FakeNativeBufferObfuscated {
        ByteBuffer f;
        long a;
    }

    private static final class FakeNativeBufferAmbiguous {
        ByteBuffer a;
        ByteBuffer b;
    }

    @Test
    public void shouldKeepChannelFlagsClassifiesBroadcastChannelsVsSupergroups() {
        // 2/3 mode (Groups ON, Channels OFF)
        assertFalse(ShowDeletedMessages.shouldKeepChannelFlags(true, false, true, false));   // Broadcast channel -> drop
        assertTrue(ShowDeletedMessages.shouldKeepChannelFlags(false, true, true, false));    // Supergroup -> keep
        assertTrue(ShowDeletedMessages.shouldKeepChannelFlags(true, true, true, false));     // Hybrid/gigagroup -> keep
        assertTrue(ShowDeletedMessages.shouldKeepChannelFlags(false, false, true, false));   // Basic/other -> keep

        // Channels-only mode (Groups OFF, Channels ON)
        assertTrue(ShowDeletedMessages.shouldKeepChannelFlags(true, false, false, true));    // Broadcast channel -> keep
        assertFalse(ShowDeletedMessages.shouldKeepChannelFlags(false, true, false, true));   // Supergroup -> drop

        // Both ON or both OFF short-circuit uniformly
        assertTrue(ShowDeletedMessages.shouldKeepChannelFlags(true, false, true, true));
        assertTrue(ShowDeletedMessages.shouldKeepChannelFlags(false, true, true, true));
        assertFalse(ShowDeletedMessages.shouldKeepChannelFlags(true, false, false, false));
        assertFalse(ShowDeletedMessages.shouldKeepChannelFlags(false, true, false, false));
    }

    @Test
    public void shouldKeepNonChannelFlagAndUidFilterRespectPrivateVsBasicGroups() {
        // Both off -> never keep
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelFlag(Boolean.TRUE, false, false));
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelFlag(Boolean.FALSE, false, false));
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelFlag(null, false, false));

        // Private ON, Groups OFF
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelFlag(Boolean.TRUE, true, false));
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelFlag(Boolean.FALSE, true, false));
        // Unknown in RAM defers to SQLite uid inspection
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelFlag(null, true, false));

        // Private OFF, Groups ON
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelFlag(Boolean.TRUE, false, true));
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelFlag(Boolean.FALSE, false, true));
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelFlag(null, false, true));

        // SQLite uid classification (uid > 0 = private, uid < 0 = basic group)
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelUid(123456L, true, false));
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelUid(-98765L, true, false));
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelUid(123456L, false, true));
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelUid(-98765L, false, true));
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelUid(123456L, true, true));
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelUid(-98765L, true, true));
        assertFalse(ShowDeletedMessages.shouldKeepNonChannelUid(0L, false, false));
        assertTrue(ShowDeletedMessages.shouldKeepNonChannelUid(0L, true, false));
    }

    @Test
    public void shouldSkipStorageDeleteModeOnlySkipsWelcomeMessagesCleanup() {
        assertTrue(ShowDeletedMessages.shouldSkipStorageDeleteMode(9));
        assertFalse(ShowDeletedMessages.shouldSkipStorageDeleteMode(0));
        assertTrue(ShowDeletedMessages.shouldSkipStorageDeleteMode(1));
        assertTrue(ShowDeletedMessages.shouldSkipStorageDeleteMode(5));
        assertTrue(ShowDeletedMessages.shouldSkipStorageDeleteMode(-1));
    }

    @Test
    public void extractPositiveIdsFiltersInvalidEntries() {
        List<Object> raw = Arrays.asList(10, 0, -5, "bad", null, 42);
        ArrayList<Integer> out = ShowDeletedMessages.extractPositiveIds(raw);
        assertEquals(Arrays.asList(10, 42), out);
        assertEquals(Collections.emptyList(), ShowDeletedMessages.extractPositiveIds(null));
    }

    @Test
    public void resolvesCurrentAccountFromBaseControllerAndNotificationCenter() {
        assertEquals(2, MessagesStorage.resolveAccountFromController(new FakeMessagesStorageNamed(2)));
        assertEquals(1, MessagesStorage.resolveAccountFromController(new FakeMessagesStorageObfuscated(1)));
        assertEquals(-1, MessagesStorage.resolveAccountFromController(null));

        assertEquals(3, NotificationCenter.resolveAccountFromObject(new FakeNotificationCenterNamed(3)));

        FakeNotificationCenterObfuscated nc0 = new FakeNotificationCenterObfuscated();
        FakeNotificationCenterObfuscated nc2 = new FakeNotificationCenterObfuscated();
        FakeNotificationCenterObfuscated.X5[0] = nc0;
        FakeNotificationCenterObfuscated.X5[2] = nc2;
        assertEquals(0, NotificationCenter.resolveAccountFromObject(nc0));
        assertEquals(2, NotificationCenter.resolveAccountFromObject(nc2));
        assertEquals(-1, NotificationCenter.resolveAccountFromObject(new FakeNotificationCenterObfuscated()));
    }

    @Test
    public void deletedMessagesConfigFormatsComposableBadgePartsColorsAndDeltas() {
        long sampleMs = 1_700_000_000_000L;
        int icon = DeletedMessagesConfig.PART_ICON;
        int text = DeletedMessagesConfig.PART_TEXT;
        int time = DeletedMessagesConfig.PART_TIME;

        // Normalization & non-empty toggle guard
        assertEquals(text, DeletedMessagesConfig.normalizeBadgeParts(0));
        assertEquals(text, DeletedMessagesConfig.togglePartBit(text, text, false)); // cannot turn off last part
        assertEquals(icon | text, DeletedMessagesConfig.togglePartBit(text, icon, true));
        assertEquals(icon, DeletedMessagesConfig.togglePartBit(icon | text, text, false));

        // Icon presence across combinations
        assertFalse(DeletedMessagesConfig.includesIcon(text));
        assertTrue(DeletedMessagesConfig.includesIcon(icon));
        assertTrue(DeletedMessagesConfig.includesIcon(icon | text));
        assertTrue(DeletedMessagesConfig.includesIcon(icon | time));
        assertTrue(DeletedMessagesConfig.includesIcon(icon | text | time));

        // All 7 combinations of text formatting
        assertEquals("deleted", DeletedMessagesConfig.formatBadgeText("deleted", text, sampleMs));
        assertEquals("", DeletedMessagesConfig.formatBadgeText("deleted", icon, sampleMs));
        assertEquals("deleted", DeletedMessagesConfig.formatBadgeText("deleted", icon | text, sampleMs));

        String textTime = DeletedMessagesConfig.formatBadgeText("deleted", text | time, sampleMs);
        assertTrue(textTime.startsWith("deleted \u00B7 ") && textTime.length() >= "deleted \u00B7 00:00".length());
        assertEquals(textTime, DeletedMessagesConfig.formatBadgeText("deleted", icon | text | time, sampleMs));
        assertEquals("deleted", DeletedMessagesConfig.formatBadgeText("deleted", text | time, 0L));

        String timeOnly = DeletedMessagesConfig.formatBadgeText("deleted", time, sampleMs);
        assertEquals(5, timeOnly.length()); // HH:mm
        assertEquals(':', timeOnly.charAt(2));
        assertEquals(timeOnly, DeletedMessagesConfig.formatBadgeText("deleted", icon | time, sampleMs));
        assertEquals("", DeletedMessagesConfig.formatBadgeText("deleted", icon | time, 0L));
        assertEquals("deleted", DeletedMessagesConfig.formatBadgeText("deleted", time, 0L)); // fallback when no timestamp
        assertEquals("deleted", DeletedMessagesConfig.formatBadgeText("", 0, 0L));

        assertEquals(DeletedMessagesConfig.COLOR_PRESETS[0], DeletedMessagesConfig.resolveBadgeColor(-1));
        assertEquals(DeletedMessagesConfig.COLOR_PRESETS[0], DeletedMessagesConfig.resolveBadgeColor(99));
        assertEquals(DeletedMessagesConfig.COLOR_PRESETS[3], DeletedMessagesConfig.resolveBadgeColor(DeletedMessagesConfig.COLOR_BLUE));

        assertEquals("", DeletedMessagesConfig.formatDeletionDelta(0L, sampleMs));
        assertEquals("0s", DeletedMessagesConfig.formatDeletionDelta(1000L, 900_000L));
        assertEquals("45s", DeletedMessagesConfig.formatDeletionDelta(1000L, 1_045_000L));
        assertEquals("2m 5s", DeletedMessagesConfig.formatDeletionDelta(1000L, 1_125_000L));
        assertEquals("3h 10m", DeletedMessagesConfig.formatDeletionDelta(1000L, 1_000_000L + (3 * 3600 + 10 * 60) * 1000L));
        assertEquals("2d 4h", DeletedMessagesConfig.formatDeletionDelta(1000L, 1_000_000L + (52 * 3600) * 1000L));
    }

    @Test
    public void deletedMessagesConfigTtlAndExcludedDialogsCodecWorkCleanly() {
        assertEquals(0, DeletedMessagesConfig.normalizeTtlDays(-5));
        assertEquals(0, DeletedMessagesConfig.normalizeTtlDays(0));
        assertEquals(7, DeletedMessagesConfig.normalizeTtlDays(7));
        assertEquals(30, DeletedMessagesConfig.normalizeTtlDays(30));

        Map<Long, String> input = new LinkedHashMap<>();
        input.put(-100123456L, "Tech\tGroup\nNews");
        input.put(555777L, "Alice");
        String encoded = DeletedMessagesConfig.encodeExcludedDialogs(input);
        Map<Long, String> parsed = DeletedMessagesConfig.parseExcludedDialogs(encoded + "\n\nbadline\n0\tZero");

        assertEquals(2, parsed.size());
        assertEquals("Tech Group News", parsed.get(-100123456L));
        assertEquals("Alice", parsed.get(555777L));
        assertTrue(DeletedMessagesConfig.isDialogExcluded(parsed, -100123456L));
        assertTrue(DeletedMessagesConfig.isDialogExcluded(parsed, 555777L));
        assertFalse(DeletedMessagesConfig.isDialogExcluded(parsed, 999L));
        assertFalse(DeletedMessagesConfig.isDialogExcluded(parsed, 0L));
    }

    @Test
    public void vaultJsonRoundtripAndTimestampCacheWork() {
        byte[] rawBlob = new byte[]{0x01, 0x02, 0x03, 0x04, 0x00, 0x00, 0x00, (byte) 0x80, 0x7F};
        VaultModels.DeletedEntry e1 = new VaultModels.DeletedEntry(
                0,
                -100999888L,
                42,
                777111L,
                "Nguyễn \"Văn\" A",
                "Nhóm Dev\nTeleVip",
                "Xin chào! Line 2 with \\slash and \"quotes\" \uD83D\uDE80",
                "[Photo]",
                1_700_000_100L,
                1_700_000_250_000L,
                true,
                rawBlob);
        VaultModels.DeletedEntry e2 = new VaultModels.DeletedEntry(
                0,
                12345L,
                99,
                12345L,
                "Bob",
                "Bob",
                "Plain message",
                "",
                1_700_000_300L,
                1_700_000_400_000L,
                false,
                null);

        String json = VaultBackupCodec.serializeToJson(Arrays.asList(e1, e2), Collections.emptyList(), false);
        VaultBackupCodec.ImportBundle parsedBundle = VaultBackupCodec.parseFromJson(json, 1, null);
        assertTrue(parsedBundle.validFormat);
        List<VaultModels.DeletedEntry> parsed = parsedBundle.deletedEntries;
        assertEquals(2, parsed.size());

        VaultModels.DeletedEntry p1 = parsed.get(0);
        assertEquals(1, p1.account);
        assertEquals(-100999888L, p1.dialogId);
        assertEquals(42, p1.msgId);
        assertEquals(777111L, p1.senderId);
        assertEquals("Nguyễn \"Văn\" A", p1.senderName);
        assertEquals("Nhóm Dev\nTeleVip", p1.dialogTitle);
        assertEquals("Xin chào! Line 2 with \\slash and \"quotes\" \uD83D\uDE80", p1.messageText);
        assertEquals("[Photo]", p1.mediaSummary);
        assertEquals(1_700_000_100L, p1.sentAtSec);
        assertEquals(1_700_000_250_000L, p1.deletedAtMs);
        assertTrue(p1.isChannel);
        assertArrayEquals(rawBlob, p1.rawData);

        VaultModels.DeletedEntry p2 = parsed.get(1);
        assertEquals(12345L, p2.dialogId);
        assertEquals(99, p2.msgId);
        assertFalse(p2.isChannel);
        assertNull(p2.rawData);

        assertFalse(VaultBackupCodec.parseFromJson("", 0, null).validFormat);
        assertFalse(VaultBackupCodec.parseFromJson("{invalid", 0, null).validFormat);

        // Lock-free timestamp cache (non-channel fallback + zero cross-channel collision)
        VaultDatabase.putTimestampCache(2, 555L, 777, 1_712_345_678_000L, false);
        assertEquals(1_712_345_678_000L, VaultDatabase.getCachedDeletedAtMs(2, 555L, 777, false));
        assertEquals(1_712_345_678_000L, VaultDatabase.getCachedDeletedAtMs(2, 0L, 777, false));
        assertEquals(0L, VaultDatabase.getCachedDeletedAtMs(2, 555L, 888, false));

        // Channel message IDs are per-channel and must never bleed across channels
        VaultDatabase.putTimestampCache(2, -100111L, 12, 1_712_999_000_000L, true);
        assertEquals(1_712_999_000_000L, VaultDatabase.getCachedDeletedAtMs(2, -100111L, 12, true));
        assertEquals(0L, VaultDatabase.getCachedDeletedAtMs(2, -100222L, 12, true));
        assertEquals(0L, VaultDatabase.getCachedDeletedAtMs(2, 0L, 12, false));

        // Safe bounded UTF-8 file stream reader
        try {
            byte[] utf8 = json.getBytes(StandardCharsets.UTF_8);
            assertEquals(json, VaultBackupCodec.readUtf8StreamBounded(new ByteArrayInputStream(utf8), utf8.length + 16));
            assertNull(VaultBackupCodec.readUtf8StreamBounded(new ByteArrayInputStream(utf8), 8));
            assertNull(VaultBackupCodec.readUtf8StreamBounded(null, 1024));
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    public void nativeByteBufferResolvesNamedAndObfuscatedByteBufferField() {
        Field named = NativeByteBuffer.findByteBufferField(FakeNativeBufferNamed.class);
        assertNotNull(named);
        assertEquals("buffer", named.getName());

        Field obf = NativeByteBuffer.findByteBufferField(FakeNativeBufferObfuscated.class);
        assertNotNull(obf);
        assertEquals("f", obf.getName());

        assertNull(NativeByteBuffer.findByteBufferField(FakeNativeBufferAmbiguous.class));
        assertNull(NativeByteBuffer.findByteBufferField(null));
    }

    // Mock R8-obfuscated TL classes mirroring Nekogram/Momogram (short renamed classes & fields)
    private static class ObfMsg {
        Object i; // media
    }
    private static class ObfMedia {
        Object e; // photo
        Object f; // geo
        Object C; // webpage
        String x; // phone_number
        Object L; // storyItem
        Object r; // document
        boolean S; // video
        boolean T; // round
        boolean U; // voice
    }
    private static final class ObfEmptyMedia extends ObfMedia {}
    private static final class ObfPollMedia extends ObfMedia {}
    private static final class ObfDiceMedia extends ObfMedia {}
    private static final class ObfDoc {
        String h; // mime_type
        List<Object> o; // attributes
    }
    private static class ObfDocAttr {
        boolean v; // voice
        boolean rm; // round_message
        String fn; // file_name
    }
    private static final class ObfAttrAudio extends ObfDocAttr {}
    private static final class ObfAttrVideo extends ObfDocAttr {}
    private static final class ObfAttrFilename extends ObfDocAttr {}

    @Test
    public void describeMessageMediaSupportsR8ObfuscatedClassesAndFields() throws Exception {
        String json = "{"
                + "\"classes\":["
                + "{\"o\":\"org.telegram.tgnet.TLRPC$TL_messageMediaEmpty\",\"r\":\"" + ObfEmptyMedia.class.getName() + "\"},"
                + "{\"o\":\"org.telegram.tgnet.TLRPC$TL_messageMediaPoll\",\"r\":\"" + ObfPollMedia.class.getName() + "\"},"
                + "{\"o\":\"org.telegram.tgnet.TLRPC$TL_messageMediaDice\",\"r\":\"" + ObfDiceMedia.class.getName() + "\"},"
                + "{\"o\":\"org.telegram.tgnet.TLRPC$TL_documentAttributeAudio\",\"r\":\"" + ObfAttrAudio.class.getName() + "\"},"
                + "{\"o\":\"org.telegram.tgnet.TLRPC$TL_documentAttributeVideo\",\"r\":\"" + ObfAttrVideo.class.getName() + "\"},"
                + "{\"o\":\"org.telegram.tgnet.TLRPC$TL_documentAttributeFilename\",\"r\":\"" + ObfAttrFilename.class.getName() + "\"}"
                + "],"
                + "\"fields\":["
                + "{\"c\":\"TLRPC$Message\",\"o\":\"media\",\"r\":\"i\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"photo\",\"r\":\"e\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"geo\",\"r\":\"f\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"webpage\",\"r\":\"C\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"phone_number\",\"r\":\"x\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"storyItem\",\"r\":\"L\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"document\",\"r\":\"r\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"video\",\"r\":\"S\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"round\",\"r\":\"T\"},"
                + "{\"c\":\"TLRPC$MessageMedia\",\"o\":\"voice\",\"r\":\"U\"},"
                + "{\"c\":\"TLRPC$Document\",\"o\":\"mime_type\",\"r\":\"h\"},"
                + "{\"c\":\"TLRPC$Document\",\"o\":\"attributes\",\"r\":\"o\"},"
                + "{\"c\":\"TLRPC$DocumentAttribute\",\"o\":\"voice\",\"r\":\"v\"},"
                + "{\"c\":\"TLRPC$DocumentAttribute\",\"o\":\"round_message\",\"r\":\"rm\"},"
                + "{\"c\":\"TLRPC$DocumentAttribute\",\"o\":\"file_name\",\"r\":\"fn\"}"
                + "],"
                + "\"methods\":[]"
                + "}";

        ClientObfuscationData prev = ObfuscationManager.peekCurrent();
        try {
            ObfuscationManager.setCurrentForTest(ClientObfuscationData.parse(json));

            ObfMsg msg = new ObfMsg();
            msg.i = new ObfEmptyMedia();
            assertEquals("", DeletedMessageStorage.describeMessageMedia(msg));

            msg.i = new ObfPollMedia();
            assertEquals("[Poll]", DeletedMessageStorage.describeMessageMedia(msg));

            msg.i = new ObfDiceMedia();
            assertEquals("[Dice]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfMedia photo = new ObfMedia();
            photo.e = new Object();
            msg.i = photo;
            assertEquals("[Photo]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfMedia geo = new ObfMedia();
            geo.f = new Object();
            msg.i = geo;
            assertEquals("[Location]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfMedia contact = new ObfMedia();
            contact.x = "+15550001234";
            msg.i = contact;
            assertEquals("[Contact]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfMedia link = new ObfMedia();
            link.C = new Object();
            msg.i = link;
            assertEquals("[Link]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfMedia story = new ObfMedia();
            story.L = new Object();
            msg.i = story;
            assertEquals("[Story]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfMedia voice = new ObfMedia();
            voice.r = new ObfDoc();
            voice.U = true;
            msg.i = voice;
            assertEquals("[Voice]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfMedia round = new ObfMedia();
            round.r = new ObfDoc();
            round.T = true;
            msg.i = round;
            assertEquals("[Video Note]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfDoc stickerDoc = new ObfDoc();
            stickerDoc.h = "application/x-tgsticker";
            ObfMedia sticker = new ObfMedia();
            sticker.r = stickerDoc;
            msg.i = sticker;
            assertEquals("[Sticker]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfDoc gifDoc = new ObfDoc();
            gifDoc.h = "image/gif";
            ObfMedia gif = new ObfMedia();
            gif.r = gifDoc;
            msg.i = gif;
            assertEquals("[GIF]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfAttrAudio attrAudioVoice = new ObfAttrAudio();
            attrAudioVoice.v = true;
            ObfDoc attrVoiceDoc = new ObfDoc();
            attrVoiceDoc.o = Collections.singletonList(attrAudioVoice);
            ObfMedia attrVoiceMsg = new ObfMedia();
            attrVoiceMsg.r = attrVoiceDoc;
            msg.i = attrVoiceMsg;
            assertEquals("[Voice]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfAttrVideo attrVideoRound = new ObfAttrVideo();
            attrVideoRound.rm = true;
            ObfDoc attrRoundDoc = new ObfDoc();
            attrRoundDoc.o = Collections.singletonList(attrVideoRound);
            ObfMedia attrRoundMsg = new ObfMedia();
            attrRoundMsg.r = attrRoundDoc;
            msg.i = attrRoundMsg;
            assertEquals("[Video Note]", DeletedMessageStorage.describeMessageMedia(msg));

            ObfAttrFilename attrFile = new ObfAttrFilename();
            attrFile.fn = "secret_plan.pdf";
            ObfDoc attrFileDoc = new ObfDoc();
            attrFileDoc.h = "application/pdf";
            attrFileDoc.o = Collections.singletonList(attrFile);
            ObfMedia attrFileMsg = new ObfMedia();
            attrFileMsg.r = attrFileDoc;
            msg.i = attrFileMsg;
            assertEquals("[File: secret_plan.pdf]", DeletedMessageStorage.describeMessageMedia(msg));
        } finally {
            ObfuscationManager.setCurrentForTest(prev);
        }
    }

    @Test
    public void outgoingFlagsAndDialogWipeModesClassifyAccurately() {
        // TLRPC$Message out flag is bit 1 (value 2)
        assertTrue(ShowDeletedMessages.isOutgoingFlags(2));
        assertTrue(ShowDeletedMessages.isOutgoingFlags(2 | ShowDeletedMessages.FLAG_DELETED));
        assertFalse(ShowDeletedMessages.isOutgoingFlags(0));
        assertFalse(ShowDeletedMessages.isOutgoingFlags(1));
        assertFalse(ShowDeletedMessages.isOutgoingFlags(ShowDeletedMessages.FLAG_DELETED));

        // MessagesController#deleteDialog7 isOnlyHistory modes:
        // 0 = local delete chat, 1 = local clear history, 2 = remote server wipe
        assertTrue(ShowDeletedMessages.isLocalDialogWipeMode(0));
        assertTrue(ShowDeletedMessages.isLocalDialogWipeMode(1));
        assertFalse(ShowDeletedMessages.isLocalDialogWipeMode(2));

        assertTrue(ShowDeletedMessages.isRemoteDialogWipeMode(2));
        assertFalse(ShowDeletedMessages.isRemoteDialogWipeMode(0));
        assertFalse(ShowDeletedMessages.isRemoteDialogWipeMode(1));
    }

    @Test
    public void deletedMessagesConfigSnapshotPreservesNewBehaviorToggles() {
        DeletedMessagesConfig.Snapshot snap = new DeletedMessagesConfig.Snapshot(
                true,
                true,
                true,
                DeletedMessagesConfig.DEFAULT_BADGE_PARTS,
                DeletedMessagesConfig.COLOR_RED,
                30,
                Collections.singletonMap(-100555L, "Muted Chat"));
        assertTrue(snap.ignoreBots);
        assertTrue(snap.ignoreOwnMessages);
        assertTrue(snap.highlightBubble);
        assertEquals(DeletedMessagesConfig.DEFAULT_BADGE_PARTS, snap.badgeParts);
        assertEquals(DeletedMessagesConfig.COLOR_RED, snap.colorPreset);
        assertEquals(30, snap.ttlDays);
        assertTrue(snap.isDialogExcluded(-100555L));
        assertFalse(snap.isDialogExcluded(123L));
    }

    @Test
    public void vaultMediaStoreCopiesAtomicallyDeduplicatesSanitizesAndDetectsTypes() throws Exception {
        // Extension sanitization & type classification
        assertEquals(".jpg", VaultMediaStore.extractSafeExtension("photo_123.JPG"));
        assertEquals(".ogg", VaultMediaStore.extractSafeExtension("/cache/voice.ogg"));
        assertEquals("", VaultMediaStore.extractSafeExtension("no_ext"));
        assertEquals("", VaultMediaStore.extractSafeExtension("evil.exe/../../x"));
        assertEquals("", VaultMediaStore.extractSafeExtension("too.verylongextension"));

        assertTrue(VaultMediaStore.isImageFile("/a/b/pic.jpeg"));
        assertTrue(VaultMediaStore.isImageFile("/a/b/pic.webp"));
        assertFalse(VaultMediaStore.isImageFile("/a/b/voice.ogg"));

        assertTrue(VaultMediaStore.isAudioFile("/a/b/voice.ogg"));
        assertTrue(VaultMediaStore.isAudioFile("/a/b/song.mp3"));
        assertFalse(VaultMediaStore.isAudioFile("/a/b/pic.jpg"));

        assertEquals("image/jpeg", VaultMediaStore.guessMimeType("a.jpg"));
        assertEquals("audio/ogg", VaultMediaStore.guessMimeType("voice.ogg"));
        assertEquals("video/mp4", VaultMediaStore.guessMimeType("clip.mp4"));
        assertEquals("application/pdf", VaultMediaStore.guessMimeType("doc.pdf"));
        assertEquals("application/octet-stream", VaultMediaStore.guessMimeType("bin.unknown"));

        // Uncapped atomic copy + dedup
        File tmpRoot = Files.createTempDirectory("televip_media_vault_test").toFile();
        File vaultDir = new File(tmpRoot, "media");
        try {
            File srcSmall = new File(tmpRoot, "photo.jpg");
            byte[] payload1 = new byte[120];
            Arrays.fill(payload1, (byte) 0x5A);
            try (FileOutputStream fos = new FileOutputStream(srcSmall)) {
                fos.write(payload1);
            }

            String saved1 = VaultMediaStore.backupFileToDir(vaultDir, 0, -1001L, 10, srcSmall);
            assertFalse(saved1.isEmpty());
            File savedFile1 = new File(saved1);
            assertTrue(savedFile1.isFile());
            assertEquals(120L, savedFile1.length());
            assertEquals("acc0_-1001_10.jpg", savedFile1.getName());

            // Deduplication reuses identical existing file
            String savedDup = VaultMediaStore.backupFileToDir(vaultDir, 0, -1001L, 10, srcSmall);
            assertEquals(saved1, savedDup);

            String saved2 = VaultMediaStore.backupFileToDir(vaultDir, 0, -1001L, 11, srcSmall);
            assertFalse(saved2.isEmpty());

            // Larger files copy cleanly without artificial 15MB/200MB caps
            File srcLarge = new File(tmpRoot, "big.mp4");
            try (FileOutputStream fos = new FileOutputStream(srcLarge)) {
                fos.write(new byte[2500]);
            }
            String savedLarge = VaultMediaStore.backupFileToDir(vaultDir, 0, -1001L, 13, srcLarge);
            assertFalse(savedLarge.isEmpty());
            assertTrue(new File(savedLarge).isFile());
        } finally {
            File[] children = vaultDir.listFiles();
            if (children != null) {
                for (File f : children) //noinspection ResultOfMethodCallIgnored
                    f.delete();
            }
            //noinspection ResultOfMethodCallIgnored
            vaultDir.delete();
            File[] rootChildren = tmpRoot.listFiles();
            if (rootChildren != null) {
                for (File f : rootChildren) //noinspection ResultOfMethodCallIgnored
                    f.delete();
            }
            //noinspection ResultOfMethodCallIgnored
            tmpRoot.delete();
        }
    }

    @Test
    public void isSendQueueInternalCleanupDetectsOutgoingSendCleanup() {
        assertTrue(ShowDeletedMessages.isSendQueueInternalCleanup(
                new Object[]{0L, Collections.singletonList(10), false, false, 0}));
        assertFalse(ShowDeletedMessages.isSendQueueInternalCleanup(
                new Object[]{0L, Collections.singletonList(10), false, true, 0}));
        assertFalse(ShowDeletedMessages.isSendQueueInternalCleanup(
                new Object[]{0L, Collections.singletonList(10), true, false, 0}));
        assertFalse(ShowDeletedMessages.isSendQueueInternalCleanup(
                new Object[]{0L, Collections.singletonList(10), true, true, 0}));
        assertFalse(ShowDeletedMessages.isSendQueueInternalCleanup(
                new Object[]{0L, Collections.singletonList(10), false}));
        assertFalse(ShowDeletedMessages.isSendQueueInternalCleanup(new Object[0]));
        assertFalse(ShowDeletedMessages.isSendQueueInternalCleanup(null));
    }

    @Test
    public void classifyStorageDialogIdHandlesZeroNegativeAndChannelFallback() {
        assertEquals(0L, ShowDeletedMessages.classifyStorageDialogId(null, 0L));
        assertEquals(-100123L, ShowDeletedMessages.classifyStorageDialogId(null, -100123L));
        assertEquals(-12345L, ShowDeletedMessages.classifyStorageDialogId(null, 12345L));
    }

    @SuppressWarnings("unused")
    private static final class FakeLongSparseArray {
        private final long[] keys;
        private final Object[] values;

        FakeLongSparseArray(long[] keys, Object[] values) {
            this.keys = keys;
            this.values = values;
        }

        public int size() {
            return keys.length;
        }

        public long keyAt(int idx) {
            return keys[idx];
        }

        public Object valueAt(int idx) {
            return values[idx];
        }
    }

    @Test
    public void scopedLocalDeleteAllowsIsolateAccountsAndScopesAndGuardEdits() {
        ShowDeletedMessages.clearLocalDeleteAllowsForTests();
        try {
            ShowDeletedMessages.allowLocalDeleteIds(0, 1001L, Arrays.asList(10, 11), 5_000L);
            assertTrue(ShowDeletedMessages.areAllIdsAllowed(0, 1001L, Arrays.asList(10, 11)));
            // Negative dialog/channel id normalizes to same scope within account 0
            assertTrue(ShowDeletedMessages.areAllIdsAllowed(0, -1001L, Collections.singletonList(10)));
            // Different account or different channel MUST NOT be allowed
            assertFalse(ShowDeletedMessages.areAllIdsAllowed(1, 1001L, Arrays.asList(10, 11)));
            assertFalse(ShowDeletedMessages.areAllIdsAllowed(0, 2002L, Arrays.asList(10, 11)));
            assertFalse(ShowDeletedMessages.areAllIdsAllowed(0, 0L, Collections.singletonList(10)));

            ShowDeletedMessages.allowLocalDialogWipe(0, 555L, 5_000L);
            assertTrue(ShowDeletedMessages.isDialogWipeAllowed(0, 555L));
            assertFalse(ShowDeletedMessages.isDialogWipeAllowed(1, 555L));
            assertFalse(ShowDeletedMessages.isDialogWipeAllowed(0, 556L));

            FakeLongSparseArray allowedNotif = new FakeLongSparseArray(
                    new long[]{555L, -1001L},
                    new Object[]{new ArrayList<>(Collections.singletonList(99)), new ArrayList<>(Arrays.asList(10, 11))});
            assertTrue(ShowDeletedMessages.isNotificationDeleteAllowed(0, new LongSparseArray(allowedNotif)));
            assertFalse(ShowDeletedMessages.isNotificationDeleteAllowed(1, new LongSparseArray(allowedNotif)));

            FakeLongSparseArray mixedNotif = new FakeLongSparseArray(
                    new long[]{-1001L, -2002L},
                    new Object[]{new ArrayList<>(Collections.singletonList(10)), new ArrayList<>(Collections.singletonList(10))});
            assertFalse(ShowDeletedMessages.isNotificationDeleteAllowed(0, new LongSparseArray(mixedNotif)));
        } finally {
            ShowDeletedMessages.clearLocalDeleteAllowsForTests();
        }

        // EditHistory null-text guard vs caption-removal allowance
        assertFalse(EditHistory.shouldRecordEdit("before", null));
        assertFalse(EditHistory.shouldRecordEdit("before", "before"));
        assertFalse(EditHistory.shouldRecordEdit("", "after"));
        assertFalse(EditHistory.shouldRecordEdit(null, "after"));
        assertTrue(EditHistory.shouldRecordEdit("before", ""));
        assertTrue(EditHistory.shouldRecordEdit("before", "after"));
    }

    @Test
    public void buildNativeReplayArgsAndDialogLastMidRepairHandleAllSignaturesAndTopDeletes() {
        ArrayList<Integer> ids = new ArrayList<>(Arrays.asList(101, 102));

        // 6-arg and 7-arg valid signatures
        Object[] args6 = ShowDeletedMessages.buildNativeReplayArgs(
                new Class<?>[]{long.class, ArrayList.class, boolean.class, boolean.class, int.class, int.class},
                0L, ids);
        assertNotNull(args6);
        assertArrayEquals(new Object[]{0L, ids, Boolean.FALSE, Boolean.TRUE, 0, 0}, args6);

        Object[] args7 = ShowDeletedMessages.buildNativeReplayArgs(
                new Class<?>[]{long.class, ArrayList.class, boolean.class, boolean.class, int.class, int.class, ArrayList.class},
                99L, ids);
        assertNotNull(args7);
        assertArrayEquals(new Object[]{-99L, ids, Boolean.FALSE, Boolean.TRUE, 0, 0, null}, args7);
        assertEquals(-99L, ShowDeletedMessages.toStorageDeleteDialogId(99L));
        assertEquals(-99L, ShowDeletedMessages.toStorageDeleteDialogId(-99L));
        assertEquals(0L, ShowDeletedMessages.toStorageDeleteDialogId(0L));

        // Legacy 5-arg / invalid signatures / empty inputs return null
        assertNull(ShowDeletedMessages.buildNativeReplayArgs(
                new Class<?>[]{long.class, ArrayList.class, boolean.class, boolean.class, int.class},
                777L, ids));
        assertNull(ShowDeletedMessages.buildNativeReplayArgs(
                new Class<?>[]{long.class, int.class, boolean.class, boolean.class}, 0L, ids));
        assertNull(ShowDeletedMessages.buildNativeReplayArgs(
                new Class<?>[]{long.class, ArrayList.class, boolean.class, boolean.class, int.class, int.class},
                0L, new ArrayList<>()));

        // Deleted top message or missing last_mid triggers dialog last_mid repair; surviving older deletes do not
        java.util.Set<Integer> deletedSet = new java.util.HashSet<>(Arrays.asList(500, 501));
        assertTrue(DeletedMessageStorage.shouldRepairDialogLastMid(501, deletedSet, true));
        assertTrue(DeletedMessageStorage.shouldRepairDialogLastMid(600, deletedSet, false));
        assertFalse(DeletedMessageStorage.shouldRepairDialogLastMid(600, deletedSet, true));
        assertFalse(DeletedMessageStorage.shouldRepairDialogLastMid(0, deletedSet, false));
    }

    @SuppressWarnings("unused")
    private static final class FakeHostMessagesStorage extends FakeBaseControllerNamed {
        long lastChannelId;
        ArrayList<Integer> lastIds;
        int callCount;
        long lastUpdDialogId;
        long lastUpdChannelId;
        ArrayList<Integer> lastUpdIds;
        ArrayList<Long> lastUpdAffected;
        int updCallCount;

        FakeHostMessagesStorage(int acc) {
            super(acc);
        }

        public ArrayList<Long> markMessagesAsDeleted(
                long channelId, ArrayList<Integer> messages, boolean load, boolean notify, int mode, int isScheduled) {
            this.lastChannelId = channelId;
            this.lastIds = new ArrayList<>(messages);
            this.callCount++;
            ArrayList<Long> affected = new ArrayList<>();
            affected.add(channelId);
            return affected;
        }

        public void updateDialogsWithDeletedMessages(
                long dialogId, long channelId, ArrayList<Integer> messages, ArrayList<Long> affectedDialogs) {
            this.lastUpdDialogId = dialogId;
            this.lastUpdChannelId = channelId;
            this.lastUpdIds = new ArrayList<>(messages);
            this.lastUpdAffected = affectedDialogs != null ? new ArrayList<>(affectedDialogs) : null;
            this.updCallCount++;
        }
    }

    @Test
    public void replayNativeMarkMessagesAsDeletedInvokesUnderlyingHostObjectNotWrapper() {
        FakeHostMessagesStorage host = new FakeHostMessagesStorage(2);
        MessagesStorage wrapper = new MessagesStorage(host);
        ArrayList<Integer> ids = new ArrayList<>(Arrays.asList(42, 43));

        try {
            assertTrue(ShowDeletedMessages.replayNativeMarkMessagesAsDeleted(wrapper, 100999L, ids));
            assertEquals(1, host.callCount);
            assertEquals(-100999L, host.lastChannelId);
            assertEquals(ids, host.lastIds);
            assertEquals(1, host.updCallCount);
            assertEquals(-100999L, host.lastUpdDialogId);
            assertEquals(100999L, host.lastUpdChannelId);
            assertEquals(ids, host.lastUpdIds);
            assertEquals(Collections.singletonList(-100999L), host.lastUpdAffected);
        } finally {
            ShowDeletedMessages.clearLocalDeleteAllowsForTests();
        }
    }

    private static class TL_messages_savedDialogs {}
    private static final class TL_messages_savedDialogsSlice extends TL_messages_savedDialogs {}
    private static final class TL_messages_savedDialogsNotModified {}

    @Test
    public void isTlInstanceRejectsSiblingSubstringMatchesWhenMapped() {
        ClassLoader prevLoader = com.magiii.televipnext.core.utils.Utils.classLoader;
        com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData prevData =
                com.magiii.televipnext.telegram.obfuscate.ObfuscationManager.peekCurrent();
        com.magiii.televipnext.telegram.obfuscate.ObfuscationManager.setCurrentForTest(
                com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData.fromMaps(
                        Collections.singletonMap(
                                com.magiii.televipnext.core.classes.ClassNames.TL_MESSAGES_SAVED_DIALOGS,
                                TL_messages_savedDialogs.class.getName()),
                        Collections.emptyMap(),
                        Collections.emptyMap(),
                        Collections.emptyMap()));
        try {
            com.magiii.televipnext.core.utils.Utils.classLoader = ShowDeletedMessagesTest.class.getClassLoader();
            assertTrue(com.magiii.televipnext.core.classes.ClassLoad.isTlInstance(
                    new TL_messages_savedDialogs(),
                    com.magiii.televipnext.core.classes.ClassNames.TL_MESSAGES_SAVED_DIALOGS,
                    "TL_messages_savedDialogs"));
            assertTrue(com.magiii.televipnext.core.classes.ClassLoad.isTlInstance(
                    new TL_messages_savedDialogsSlice(),
                    com.magiii.televipnext.core.classes.ClassNames.TL_MESSAGES_SAVED_DIALOGS,
                    "TL_messages_savedDialogs"));
            assertFalse(com.magiii.televipnext.core.classes.ClassLoad.isTlInstance(
                    new TL_messages_savedDialogsNotModified(),
                    com.magiii.televipnext.core.classes.ClassNames.TL_MESSAGES_SAVED_DIALOGS,
                    "TL_messages_savedDialogs"));
        } finally {
            com.magiii.televipnext.core.utils.Utils.classLoader = prevLoader;
            com.magiii.televipnext.telegram.obfuscate.ObfuscationManager.setCurrentForTest(prevData);
        }
    }

    @Test
    public void negativeLocalPendingUploadIdsAreNeverBlocked() {
        ShowDeletedMessages.clearLocalDeleteAllowsForTests();
        try {
            assertFalse(ShowDeletedMessages.hasPositiveId(Arrays.asList(-210001, -210002, 0)));
            assertTrue(ShowDeletedMessages.hasPositiveId(Arrays.asList(-210001, 42)));
            assertFalse(ShowDeletedMessages.hasPositiveId(Collections.emptyList()));
            assertFalse(ShowDeletedMessages.hasPositiveId(null));

            assertEquals(Arrays.asList(-210001, 0),
                    ShowDeletedMessages.extractNonPositiveIds(Arrays.asList(-210001, 42, 0, "bad", null)));
            assertEquals(Collections.emptyList(),
                    ShowDeletedMessages.extractNonPositiveIds(Arrays.asList(1, 2)));

            // Pure negative pending/upload cancel IDs are allowed even without prior allowLocalDeleteIds
            assertTrue(ShowDeletedMessages.areAllIdsAllowed(0, 0L, Collections.singletonList(-210001)));
            assertTrue(ShowDeletedMessages.areAllIdsAllowed(0, 12345L, Arrays.asList(-210001, -210002)));
            assertTrue(ShowDeletedMessages.areAllIdsAllowed(-1, 0L, Collections.singletonList(-210001)));

            // Mixed negative + disallowed positive must NOT allow the protected positive ID
            assertFalse(ShowDeletedMessages.areAllIdsAllowed(0, 12345L, Arrays.asList(-210001, 99)));
            assertFalse(ShowDeletedMessages.areAllIdsAllowed(-1, 0L, Collections.singletonList(99)));

            // Mixed negative + allowed positive allows both
            ShowDeletedMessages.allowLocalDeleteIds(0, 12345L, Collections.singletonList(99), 5_000L);
            assertTrue(ShowDeletedMessages.areAllIdsAllowed(0, 12345L, Arrays.asList(-210001, 99)));

            // NotificationCenter / NotificationsController delete maps containing only local pending IDs pass through
            FakeLongSparseArray localCancelNotif = new FakeLongSparseArray(
                    new long[]{-10012345L, 555L},
                    new Object[]{
                            new ArrayList<>(Collections.singletonList(-210001)),
                            new ArrayList<>(Collections.singletonList(-210002))
                    });
            assertTrue(ShowDeletedMessages.isNotificationDeleteAllowed(0, new LongSparseArray(localCancelNotif)));
        } finally {
            ShowDeletedMessages.clearLocalDeleteAllowsForTests();
        }
    }

    @Test
    public void resolveDeleteMessagesScopesMapsDialogIdsToStorageScopes() {
        assertArrayEquals(new long[]{0L}, ShowDeletedMessages.resolveDeleteMessagesScopes(123456L, null));
        assertArrayEquals(new long[]{0L}, ShowDeletedMessages.resolveDeleteMessagesScopes(0L, null));
        assertArrayEquals(new long[]{100555L}, ShowDeletedMessages.resolveDeleteMessagesScopes(-100555L, Boolean.TRUE));
        assertArrayEquals(new long[]{0L}, ShowDeletedMessages.resolveDeleteMessagesScopes(-777L, Boolean.FALSE));
        assertArrayEquals(new long[]{0L, 777L}, ShowDeletedMessages.resolveDeleteMessagesScopes(-777L, null));
    }

    @Test
    public void deletedMessagesAllowlistAndForumTopicFilteringWorkCleanly() {
        assertEquals("-100555", DeletedMessagesConfig.targetKey(-100555L, 0L));
        assertEquals("-100555#42", DeletedMessagesConfig.targetKey(-100555L, 42L));
        assertEquals(-100555L, DeletedMessagesConfig.parseTargetDialogId("-100555#42"));
        assertEquals(42L, DeletedMessagesConfig.parseTargetTopicId("-100555#42"));
        assertEquals(0L, DeletedMessagesConfig.parseTargetTopicId("-100555"));
        assertEquals(0L, DeletedMessagesConfig.parseTargetTopicId("-100555#bad"));

        Map<String, String> excluded = new LinkedHashMap<>();
        excluded.put("-100111", "Noisy Group");
        excluded.put("-100222#15", "Dev Forum · #Spam");
        String encoded = DeletedMessagesConfig.encodeTargetMap(excluded);
        Map<String, String> decoded = DeletedMessagesConfig.parseTargetMap(encoded);
        assertEquals(excluded, decoded);

        // Exclude mode: whole-chat exclude blocks dialog completely; topic exclude blocks only that topic
        DeletedMessagesConfig.Snapshot exclSnap = new DeletedMessagesConfig.Snapshot(
                false, false, false, DeletedMessagesConfig.DEFAULT_BADGE_PARTS, 0, 0,
                DeletedMessagesConfig.FILTER_MODE_EXCLUDE, excluded, null);
        assertFalse(exclSnap.isAllowlistMode());
        assertFalse(exclSnap.canDialogEverBeProtected(-100111L));
        assertFalse(exclSnap.isTargetProtected(-100111L, 0L));
        assertTrue(exclSnap.canDialogEverBeProtected(-100222L));
        assertTrue(exclSnap.hasTopicRulesForDialog(-100222L));
        assertFalse(exclSnap.isTargetProtected(-100222L, 15L));
        assertTrue(exclSnap.isTargetProtected(-100222L, 1L));
        assertTrue(exclSnap.isTargetProtected(999L, 0L));

        // Allowlist mode: empty allowlist protects nothing; populated allowlist protects only selected chats/topics
        DeletedMessagesConfig.Snapshot emptyAllow = new DeletedMessagesConfig.Snapshot(
                false, false, false, DeletedMessagesConfig.DEFAULT_BADGE_PARTS, 0, 0,
                DeletedMessagesConfig.FILTER_MODE_ALLOWLIST, excluded, Collections.emptyMap());
        assertTrue(emptyAllow.isAllowlistMode());
        assertFalse(emptyAllow.canDialogEverBeProtected(999L));
        assertFalse(emptyAllow.isTargetProtected(999L, 0L));

        Map<String, String> allowed = new LinkedHashMap<>();
        allowed.put("555", "VIP Friend");
        allowed.put("-100333#7", "Forum · #Announcements");
        DeletedMessagesConfig.Snapshot allowSnap = new DeletedMessagesConfig.Snapshot(
                false, false, false, DeletedMessagesConfig.DEFAULT_BADGE_PARTS, 0, 0,
                DeletedMessagesConfig.FILTER_MODE_ALLOWLIST, excluded, allowed);
        assertTrue(allowSnap.canDialogEverBeProtected(555L));
        assertTrue(allowSnap.isTargetProtected(555L, 0L));
        assertTrue(allowSnap.canDialogEverBeProtected(-100333L));
        assertTrue(allowSnap.hasTopicRulesForDialog(-100333L));
        assertTrue(allowSnap.isTargetProtected(-100333L, 7L));
        assertFalse(allowSnap.isTargetProtected(-100333L, 1L));
        assertFalse(allowSnap.canDialogEverBeProtected(-100444L));

        // ForumTopicsHelper topic resolution and formatting
        assertEquals(77L, com.magiii.televipnext.features.chats.ForumTopicsHelper.resolveMessageTopicId(
                true, true, 99, 77, true));
        assertEquals(99L, com.magiii.televipnext.features.chats.ForumTopicsHelper.resolveMessageTopicId(
                true, true, 99, 0, true));
        assertEquals(1L, com.magiii.televipnext.features.chats.ForumTopicsHelper.resolveMessageTopicId(
                false, false, 0, 0, true));
        assertEquals(0L, com.magiii.televipnext.features.chats.ForumTopicsHelper.resolveMessageTopicId(
                false, false, 0, 0, false));
        assertEquals("Dev · #News",
                com.magiii.televipnext.features.chats.ForumTopicsHelper.formatChatTopicLabel("Dev", "News", 12L));
        assertEquals("Dev · #General",
                com.magiii.televipnext.features.chats.ForumTopicsHelper.formatChatTopicLabel("Dev", "", 1L));
    }

    @Test
    public void sharedMediaTablesAndCollectMediaDeleteRowsDeduplicateAndFilterInvalid() {
        assertArrayEquals(
                new String[]{"media_v4", "media_topics"},
                DeletedMessageStorage.SHARED_MEDIA_ROW_TABLES);
        assertArrayEquals(
                new String[]{"media_counts_v2", "media_counts_topics"},
                DeletedMessageStorage.SHARED_MEDIA_COUNT_TABLES);

        Map<Long, ArrayList<Integer>> input = new LinkedHashMap<>();
        input.put(-100555L, new ArrayList<>(Arrays.asList(10, 10, 20, 0, -5, null)));
        input.put(0L, new ArrayList<>(Collections.singletonList(99)));
        input.put(777L, new ArrayList<>(Collections.singletonList(42)));
        input.put(888L, null);

        List<long[]> rows = DeletedMessageStorage.collectMediaDeleteRows(input);
        assertEquals(3, rows.size());
        assertArrayEquals(new long[]{-100555L, 10L}, rows.get(0));
        assertArrayEquals(new long[]{-100555L, 20L}, rows.get(1));
        assertArrayEquals(new long[]{777L, 42L}, rows.get(2));
        assertTrue(DeletedMessageStorage.collectMediaDeleteRows(null).isEmpty());
        assertTrue(DeletedMessageStorage.collectMediaDeleteRows(Collections.emptyMap()).isEmpty());
    }

    @Test
    public void replayNativeUpdateDialogsSupportsReorderedTelegraphSignature() {
        final Object[] captured = new Object[4];
        Object fakeMsObj = new Object() {
            @SuppressWarnings("unused")
            void W1(long dialogId, ArrayList<Integer> ids, ArrayList<Long> affectedDialogs, long channelId) {
                captured[0] = dialogId;
                captured[1] = ids;
                captured[2] = affectedDialogs;
                captured[3] = channelId;
            }
        };
        ClientObfuscationData prev = ObfuscationManager.peekCurrent();
        ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(
                null,
                null,
                Collections.singletonMap("MessagesStorage#updateDialogsWithDeletedMessages", "W1"),
                null));
        try {
            ArrayList<Integer> ids = new ArrayList<>(Arrays.asList(101, 102));
            ArrayList<Long> affected = new ArrayList<>(Collections.singletonList(-100777L));
            assertTrue(ShowDeletedMessages.replayNativeUpdateDialogsWithDeletedMessages(
                    new MessagesStorage(fakeMsObj), 777L, -100777L, ids, affected));
            assertEquals(-100777L, captured[0]);
            assertEquals(ids, captured[1]);
            assertEquals(affected, captured[2]);
            assertEquals(100777L, captured[3]);
        } finally {
            ObfuscationManager.setCurrentForTest(prev);
        }
    }
}
