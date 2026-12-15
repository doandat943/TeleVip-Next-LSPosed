package com.magiii.televipnext.features.chats.export;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.magiii.televipnext.features.ghost.GhostPeerResolver;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsSession;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class FullAccountHistoryExporterTest {

    @Test
    public void writeFullExportZipWritesValidManifestIndexAndPerChatHtmlJson() throws Exception {
        FullAccountHistoryExporter.AccountMeta acc0 =
                new FullAccountHistoryExporter.AccountMeta(0, 1001L, "Main <Account>");
        FullAccountHistoryExporter.AccountMeta acc1 =
                new FullAccountHistoryExporter.AccountMeta(1, 2002L, "Work");

        ChatHistoryExporter.ExportedMessage m1 = new ChatHistoryExporter.ExportedMessage(
                10, 1001L, "You", 1700000000, "Hello <script>xss()</script>", "", true, false);
        ChatHistoryExporter.ExportedMessage m2 = new ChatHistoryExporter.ExportedMessage(
                11, 555L, "Alice", 1700000060, "Check this photo", "[Photo]", false, true);

        FullAccountHistoryExporter.ChatExportData chatA =
                new FullAccountHistoryExporter.ChatExportData(-100500L, "Group <Alpha>", Arrays.asList(m1, m2));
        FullAccountHistoryExporter.ChatExportData chatB =
                new FullAccountHistoryExporter.ChatExportData(555L, "Alice", Collections.singletonList(m2));

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        FullAccountHistoryExporter.writeFullExportZip(
                baos,
                Arrays.asList(
                        new FullAccountHistoryExporter.AccountExportData(acc0, Collections.singletonList(chatA)),
                        new FullAccountHistoryExporter.AccountExportData(acc1, Collections.singletonList(chatB))),
                1700001000000L,
                TimeZone.getTimeZone("UTC"));

        Map<String, String> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(baos.toByteArray()))) {
            ZipEntry entry;
            byte[] buf = new byte[4096];
            while ((entry = zis.getNextEntry()) != null) {
                ByteArrayOutputStream itemOut = new ByteArrayOutputStream();
                int r;
                while ((r = zis.read(buf)) > 0) {
                    itemOut.write(buf, 0, r);
                }
                entries.put(entry.getName(), new String(itemOut.toByteArray(), StandardCharsets.UTF_8));
                zis.closeEntry();
            }
        }

        assertTrue(entries.containsKey("index.html"));
        assertTrue(entries.containsKey("manifest.json"));
        assertEquals(6, entries.size()); // index.html + manifest.json + 2 * (html + json)

        String indexHtml = entries.get("index.html");
        assertNotNull(indexHtml);
        assertTrue(indexHtml.contains("Main &lt;Account&gt;"));
        assertTrue(indexHtml.contains("Group &lt;Alpha&gt;"));
        assertFalse(indexHtml.contains("<Account>"));

        JsonObject manifest = JsonParser.parseString(entries.get("manifest.json")).getAsJsonObject();
        assertEquals(FullAccountHistoryExporter.MANIFEST_FORMAT, manifest.get("format").getAsString());
        assertEquals(2, manifest.get("account_count").getAsInt());
        assertEquals(2, manifest.get("chat_count").getAsInt());
        assertEquals(3, manifest.get("message_count").getAsInt());

        JsonArray accountsArr = manifest.getAsJsonArray("accounts");
        String firstChatHtmlPath = accountsArr.get(0).getAsJsonObject()
                .getAsJsonArray("chats").get(0).getAsJsonObject()
                .get("html_path").getAsString();
        assertTrue(entries.containsKey(firstChatHtmlPath));
        String chatHtml = entries.get(firstChatHtmlPath);
        assertFalse(chatHtml.contains("<script>xss()"));
        assertTrue(chatHtml.contains("&lt;script&gt;xss()&lt;/script&gt;"));
    }

    @Test
    public void uniqueSlugAvoidsCollisionsAcrossPositiveAndNegativeDialogIds() {
        Set<String> used = new HashSet<>();
        String s1 = FullAccountHistoryExporter.uniqueSlug(used, "Test", 42L);
        String s2 = FullAccountHistoryExporter.uniqueSlug(used, "Test", -42L);
        String s3 = FullAccountHistoryExporter.uniqueSlug(used, "Test", 42L);

        assertFalse(s1.equals(s2));
        assertFalse(s1.equals(s3));
        assertFalse(s2.equals(s3));
    }

    @Test
    public void shouldSkipDialogInExportRespectsSecretChatsAndAllowHiddenFlagEvenWhenUnlocked() {
        try {
            HiddenChatsConfig.State st = new HiddenChatsConfig.State();
            String[] pin = HiddenChatsConfig.hashPin("1357");
            st.pinHash = pin[0];
            st.pinSalt = pin[1];
            st.enabled = true;
            st.hiddenDialogs.put("0", Collections.singletonList(-100555L));
            HiddenChatsConfig.save(st);

            // Unlock Vault with real PIN: Hidden chat must still be skipped unless allowHidden=true!
            HiddenChatsSession.markUnlocked(false);

            long secretDid = GhostPeerResolver.makeEncryptedDialogId(42);
            assertTrue(FullAccountHistoryExporter.shouldSkipDialogInExport(0, 0L, true));
            assertTrue(FullAccountHistoryExporter.shouldSkipDialogInExport(0, secretDid, true));
            assertTrue(FullAccountHistoryExporter.shouldSkipDialogInExport(0, -100555L, false));
            assertFalse(FullAccountHistoryExporter.shouldSkipDialogInExport(0, -100555L, true));
            assertFalse(FullAccountHistoryExporter.shouldSkipDialogInExport(0, 12345L, false));
        } finally {
            HiddenChatsSession.lockNow();
            HiddenChatsConfig.save(new HiddenChatsConfig.State());
        }
    }

    @Test
    public void writeFullExportZipHonorsFormatTimeOptionsAndCategoryTags() throws Exception {
        FullAccountHistoryExporter.AccountMeta acc =
                new FullAccountHistoryExporter.AccountMeta(0, 1001L, "Work");
        ChatHistoryExporter.ExportedMessage msg = new ChatHistoryExporter.ExportedMessage(
                5, 99L, "Bot", 1700000100, "Ping", "", false, false);
        FullAccountHistoryExporter.ChatExportData botChat =
                new FullAccountHistoryExporter.ChatExportData(
                        99L, "Notifier", ChatExportOptions.ChatCategory.BOTS, Collections.singletonList(msg));
        FullAccountHistoryExporter.ChatExportData channelChat =
                new FullAccountHistoryExporter.ChatExportData(
                        -100777L, "News", ChatExportOptions.ChatCategory.CHANNELS, Collections.singletonList(msg));

        ChatExportOptions jsonOnlyOpts = ChatExportOptions.builder()
                .maxMessagesPerChat(10_000)
                .timeRange(ChatExportOptions.TimeRange.DAYS_30)
                .format(ChatExportOptions.ExportFormat.JSON_ONLY)
                .includeHidden(false)
                .build();

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        FullAccountHistoryExporter.writeFullExportZip(
                baos,
                Collections.singletonList(new FullAccountHistoryExporter.AccountExportData(
                        acc, Arrays.asList(botChat, channelChat))),
                jsonOnlyOpts,
                1700001000000L,
                TimeZone.getTimeZone("UTC"));

        Map<String, String> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(baos.toByteArray()))) {
            ZipEntry entry;
            byte[] buf = new byte[4096];
            while ((entry = zis.getNextEntry()) != null) {
                ByteArrayOutputStream itemOut = new ByteArrayOutputStream();
                int r;
                while ((r = zis.read(buf)) > 0) itemOut.write(buf, 0, r);
                entries.put(entry.getName(), new String(itemOut.toByteArray(), StandardCharsets.UTF_8));
                zis.closeEntry();
            }
        }

        // Root index.html + manifest.json + 2 per-chat messages.json (no per-chat html)
        assertEquals(4, entries.size());
        JsonObject manifest = JsonParser.parseString(entries.get("manifest.json")).getAsJsonObject();
        assertEquals(2, manifest.get("version").getAsInt());
        JsonObject optsJson = manifest.getAsJsonObject("options");
        assertEquals(10_000, optsJson.get("max_per_chat").getAsInt());
        assertEquals(30, optsJson.get("time_range_days").getAsInt());
        assertEquals("json", optsJson.get("file_format").getAsString());

        JsonArray chats = manifest.getAsJsonArray("accounts").get(0).getAsJsonObject().getAsJsonArray("chats");
        assertEquals("bot", chats.get(0).getAsJsonObject().get("chat_type").getAsString());
        assertFalse(chats.get(0).getAsJsonObject().has("html_path"));
        String firstJsonPath = chats.get(0).getAsJsonObject().get("json_path").getAsString();
        assertTrue(entries.containsKey(firstJsonPath));

        String masterHtml = entries.get("index.html");
        assertTrue(masterHtml.contains("data-cat=\"bot\""));
        assertTrue(masterHtml.contains("data-cat=\"channel\""));
        assertTrue(masterHtml.contains(firstJsonPath));
    }
}
