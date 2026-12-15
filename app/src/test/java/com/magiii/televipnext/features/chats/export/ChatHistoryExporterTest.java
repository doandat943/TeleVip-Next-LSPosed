package com.magiii.televipnext.features.chats.export;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChatHistoryExporterTest {

    @Test
    public void buildsValidJsonHtmlAndZipArchiveWithXssEscaping() throws Exception {
        List<ChatHistoryExporter.ExportedMessage> messages = Arrays.asList(
                new ChatHistoryExporter.ExportedMessage(101, 42L, "Alice <Admin>", 1767225600,
                        "Hello <script>alert(1)</script> & welcome", "", false, false),
                new ChatHistoryExporter.ExportedMessage(102, 7L, "You", 1767225660,
                        "Saved caption", "[Photo]", true, true)
        );

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ChatHistoryExporter.writeZipArchive(
                baos, "Test <Group>", -100123456L, messages, 1767226000000L, TimeZone.getTimeZone("UTC"));

        Map<String, String> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(baos.toByteArray()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] chunk = new byte[1024];
                int n;
                while ((n = zis.read(chunk)) != -1) {
                    buf.write(chunk, 0, n);
                }
                entries.put(entry.getName(), buf.toString(StandardCharsets.UTF_8.name()));
                zis.closeEntry();
            }
        }

        assertTrue(entries.containsKey("index.html"));
        assertTrue(entries.containsKey("messages.json"));

        String html = entries.get("index.html");
        assertTrue(html.contains("Test &lt;Group&gt;"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(html.contains("[Photo]"));
        assertTrue(html.contains("Deleted"));

        JsonObject json = JsonParser.parseString(entries.get("messages.json")).getAsJsonObject();
        assertEquals(ChatHistoryExporter.FORMAT_ID, json.get("format").getAsString());
        assertEquals(-100123456L, json.get("dialog_id").getAsLong());
        assertEquals(2, json.get("message_count").getAsInt());
        assertEquals(2, json.getAsJsonArray("messages").size());

        // Streamed ZIP entries match pure-Java buildHtml & buildJson outputs byte-for-byte
        assertEquals(
                ChatHistoryExporter.buildHtml("Test <Group>", -100123456L, messages, TimeZone.getTimeZone("UTC")),
                html);
        assertEquals(
                ChatHistoryExporter.buildJson("Test <Group>", -100123456L, messages, 1767226000000L),
                entries.get("messages.json"));
    }

    @Test
    public void sanitizesArchiveFileNamesCleanly() {
        assertEquals("My_Group_2026", ChatHistoryExporter.sanitizeFileSegment("My Group / 2026!!"));
        String zipName = ChatHistoryExporter.buildArchiveFileName("Dev Chat", -100999L, 1767225600000L);
        assertTrue(zipName.startsWith("TeleVipNext_Dev_Chat_"));
        assertTrue(zipName.endsWith(".zip"));
    }

    @Test
    public void buildsDescendingLatestSqlAndFiltersForumTopicsCleanly() {
        String sql = ChatHistoryExporter.buildSelectMessagesSql("messages_v2", -100555L, 500);
        assertEquals("SELECT data, mid, date, out FROM messages_v2 WHERE uid = -100555 ORDER BY date DESC, mid DESC LIMIT 500", sql);

        String clampedSql = ChatHistoryExporter.buildSelectMessagesSql("messages_topics", 42L, 120_000);
        assertTrue(clampedSql.endsWith("LIMIT 120000"));

        String unlimitedSql = ChatHistoryExporter.buildSelectMessagesSql(
                "messages_topics", 42L, ChatExportOptions.UNLIMITED);
        assertEquals("SELECT data, mid, date, out FROM messages_topics WHERE uid = 42 ORDER BY date DESC, mid DESC",
                unlimitedSql);

        // Topic matching rules
        assertTrue(ChatHistoryExporter.matchesTopicId(120, 0, 0, false, 0L));
        assertTrue(ChatHistoryExporter.matchesTopicId(77, 0, 0, false, 77L));
        assertTrue(ChatHistoryExporter.matchesTopicId(150, 77, 149, true, 77L));
        assertTrue(ChatHistoryExporter.matchesTopicId(151, 0, 77, true, 77L));
        assertFalse(ChatHistoryExporter.matchesTopicId(152, 0, 77, false, 77L));
        assertFalse(ChatHistoryExporter.matchesTopicId(153, 88, 77, true, 77L));
    }

    @Test
    public void buildsKeysetPaginatedChunkSqlCleanly() {
        String initial = ChatHistoryExporter.buildSelectMessagesChunkSql(
                "messages_topics", -100555L, 0, 0, 500, false);
        assertEquals(
                "SELECT data, mid, date, out FROM messages_topics WHERE uid = -100555 ORDER BY date DESC, mid DESC LIMIT 500",
                initial);

        String nextChunk = ChatHistoryExporter.buildSelectMessagesChunkSql(
                "messages_topics", -100555L, 1700000100, 420, 500, true);
        assertEquals(
                "SELECT data, mid, date, out FROM messages_topics WHERE uid = -100555 AND (date < 1700000100 OR (date = 1700000100 AND mid < 420)) ORDER BY date DESC, mid DESC LIMIT 500",
                nextChunk);

        String rangedChunk = ChatHistoryExporter.buildSelectMessagesChunkSql(
                "messages_v2", 777L, 1700000900, 55, 1699900000, 250, true);
        assertEquals(
                "SELECT data, mid, date, out FROM messages_v2 WHERE uid = 777 AND date >= 1699900000 AND (date < 1700000900 OR (date = 1700000900 AND mid < 55)) ORDER BY date DESC, mid DESC LIMIT 250",
                rangedChunk);
    }

    @Test
    public void writesFormatSpecificSingleChatZipArchivesCleanly() throws Exception {
        List<ChatHistoryExporter.ExportedMessage> messages = Arrays.asList(
                new ChatHistoryExporter.ExportedMessage(1, 10L, "Alice", 1767225600, "Hi", "", false, false)
        );

        ByteArrayOutputStream htmlOnly = new ByteArrayOutputStream();
        ChatHistoryExporter.writeZipArchive(
                htmlOnly, "Solo", 10L, messages, 1767226000000L, TimeZone.getTimeZone("UTC"),
                ChatExportOptions.ExportFormat.HTML_ONLY);
        Set<String> htmlEntries = readEntryNames(htmlOnly.toByteArray());
        assertEquals(1, htmlEntries.size());
        assertTrue(htmlEntries.contains("index.html"));

        ByteArrayOutputStream jsonOnly = new ByteArrayOutputStream();
        ChatHistoryExporter.writeZipArchive(
                jsonOnly, "Solo", 10L, messages, 1767226000000L, TimeZone.getTimeZone("UTC"),
                ChatExportOptions.ExportFormat.JSON_ONLY);
        Set<String> jsonEntries = readEntryNames(jsonOnly.toByteArray());
        assertEquals(1, jsonEntries.size());
        assertTrue(jsonEntries.contains("messages.json"));
    }

    private static Set<String> readEntryNames(byte[] zipBytes) throws Exception {
        Set<String> names = new java.util.HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                names.add(e.getName());
                zis.closeEntry();
            }
        }
        return names;
    }
}
