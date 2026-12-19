package com.magiii.televipnext.features.chats.export;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.gson.stream.JsonWriter;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.ChatCategory;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.ExportFormat;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.FilterMode;
import com.magiii.televipnext.features.chats.export.ChatExportOptions.TimeRange;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsAuth;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiDialog;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection;
import com.magiii.televipnext.design.uikit.UiWrapFlowLayout;
import com.magiii.televipnext.core.utils.DownloadsFileWriter;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;

import java.io.BufferedOutputStream;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Multi-account bulk exporter streaming cached messages across all logged-in accounts and dialogs
 * into one self-contained {@code .zip} archive in {@code Downloads/} containing:
 * <ul>
 *     <li>{@code index.html} — searchable multi-account master dashboard</li>
 *     <li>{@code manifest.json} — structured account &amp; chat index ({@value #MANIFEST_FORMAT})</li>
 *     <li>{@code accounts/<accSlug>/chats/<chatSlug>/index.html} &amp; {@code messages.json}</li>
 * </ul>
 */
public final class FullAccountHistoryExporter {

    private static final UiOptionSpec OPT_SCOPE =
            UiOptionSpec.of("Scope", Keys.FullExportScopeLabel);
    private static final UiOptionSpec OPT_CHAT_SCOPE =
            UiOptionSpec.of("ChatScope", Keys.FullExportChatScopeLabel);
    private static final UiOptionSpec OPT_INCLUDE_HIDDEN =
            UiOptionSpec.of("IncludeHidden", Keys.FullExportIncludeHidden, Keys.FullExportIncludeHiddenDesc);
    private static final UiOptionSpec OPT_LIMIT =
            UiOptionSpec.of("Limit", Keys.FullExportLimitLabel);
    private static final UiOptionSpec OPT_TIME_RANGE =
            UiOptionSpec.of("TimeRange", Keys.ExportTimeRangeLabel);
    private static final UiOptionSpec OPT_FORMAT =
            UiOptionSpec.of("Format", Keys.ExportFormatLabel);
    private static final UiOptionSpec OPT_ACTION =
            UiOptionSpec.of("Action", Keys.FullExportAction);

    public static final UiSheetSpec SPEC = UiSheetSpec.row(
                    Keys.FullExport, UiSheetSpec.TAB_TOOLS, Keys.DataBackupSettings)
            .keywords("export all chats accounts history zip archive html json sao luu xuat tin nhan")
            .options(
                    OPT_SCOPE,
                    OPT_CHAT_SCOPE,
                    OPT_INCLUDE_HIDDEN,
                    OPT_LIMIT,
                    OPT_TIME_RANGE,
                    OPT_FORMAT,
                    OPT_ACTION)
            .build();

    public static final String MANIFEST_FORMAT = "televipnext_full_export";
    private static final int STREAM_BUF_CHARS = 16 * 1024;
    private static final long QUERY_TIMEOUT_SEC = 30L;

    public static final class AccountMeta {
        public final int accountIndex;
        public final long userId;
        public final String label;

        public AccountMeta(int accountIndex, long userId, String label) {
            this.accountIndex = Math.max(0, accountIndex);
            this.userId = userId;
            this.label = label != null && !label.trim().isEmpty()
                    ? label.trim()
                    : ("Account " + this.accountIndex);
        }
    }

    public static final class ChatExportData {
        public final long dialogId;
        public final String title;
        public final ChatExportOptions.ChatCategory category;
        public final List<ChatHistoryExporter.ExportedMessage> messages;

        public ChatExportData(long dialogId, String title, List<ChatHistoryExporter.ExportedMessage> messages) {
            this(dialogId, title,
                    dialogId > 0L ? ChatExportOptions.ChatCategory.PRIVATE : ChatExportOptions.ChatCategory.GROUPS,
                    messages);
        }

        public ChatExportData(
                long dialogId,
                String title,
                ChatExportOptions.ChatCategory category,
                List<ChatHistoryExporter.ExportedMessage> messages) {
            this.dialogId = dialogId;
            this.title = title != null && !title.isEmpty() ? title : ("Chat " + dialogId);
            this.category = category != null
                    ? category
                    : (dialogId > 0L ? ChatExportOptions.ChatCategory.PRIVATE : ChatExportOptions.ChatCategory.GROUPS);
            this.messages = messages != null ? messages : Collections.emptyList();
        }
    }

    public static final class CatalogDialog {
        public final int accountIndex;
        public final long dialogId;
        public final ChatExportOptions.ChatCategory category;
        public final boolean hidden;
        public final boolean encrypted;

        public CatalogDialog(
                int accountIndex,
                long dialogId,
                ChatExportOptions.ChatCategory category,
                boolean hidden,
                boolean encrypted) {
            this.accountIndex = accountIndex;
            this.dialogId = dialogId;
            this.category = category != null
                    ? category
                    : (dialogId > 0L ? ChatExportOptions.ChatCategory.PRIVATE : ChatExportOptions.ChatCategory.GROUPS);
            this.hidden = hidden;
            this.encrypted = encrypted;
        }
    }

    public static List<CatalogDialog> filterDialogs(
            List<CatalogDialog> dialogs,
            Set<Integer> selectedAccounts,
            ChatExportOptions options) {
        if (dialogs == null || dialogs.isEmpty() || options == null || !options.hasValidDialogScope()) {
            return Collections.emptyList();
        }
        List<CatalogDialog> out = new ArrayList<>();
        for (CatalogDialog d : dialogs) {
            if (d == null || d.dialogId == 0L || d.encrypted) continue;
            if (selectedAccounts != null && !selectedAccounts.contains(d.accountIndex)) continue;
            if (!options.includeHidden && d.hidden) continue;
            if (!options.matchesDialog(d.accountIndex, d.dialogId, d.category)) continue;
            out.add(d);
        }
        return out;
    }

    public static final class AccountExportData {
        public final AccountMeta account;
        public final List<ChatExportData> chats;

        public AccountExportData(AccountMeta account, List<ChatExportData> chats) {
            this.account = account;
            this.chats = chats != null ? chats : Collections.emptyList();
        }
    }

    private FullAccountHistoryExporter() {}

    // -------------------------------------------------------------------------
    // Pure-Java ZIP / HTML / manifest writers (100% JVM unit-testable)
    // -------------------------------------------------------------------------

    public static String buildFullArchiveFileName(long nowMs) {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US);
        sdf.setTimeZone(MessageTimeConfig.resolveTimeZone());
        return "TeleVipNext_AllChats_" + sdf.format(new Date(nowMs)) + ".zip";
    }

    public static String uniqueSlug(Set<String> used, String rawTitle, long id) {
        String seg = ChatHistoryExporter.sanitizeFileSegment(rawTitle);
        String idTag = (id < 0L ? "g" : "u") + Math.abs(id);
        String base = seg.isEmpty() ? idTag : (seg + "_" + idTag);
        String candidate = base;
        int suffix = 2;
        while (used.contains(candidate)) {
            candidate = base + "_" + suffix++;
        }
        used.add(candidate);
        return candidate;
    }

    public static void writeFullExportZip(
            OutputStream out,
            List<AccountExportData> accounts,
            long exportedAtMs,
            TimeZone timeZone) throws IOException {
        writeFullExportZip(
                out,
                accounts,
                ChatExportOptions.builder().maxMessagesPerChat(ChatExportOptions.UNLIMITED).build(),
                exportedAtMs,
                timeZone);
    }

    public static void writeFullExportZip(
            OutputStream out,
            List<AccountExportData> accounts,
            ChatExportOptions options,
            long exportedAtMs,
            TimeZone timeZone) throws IOException {
        TimeZone tz = timeZone != null ? timeZone : TimeZone.getDefault();
        ChatExportOptions cfg = options != null ? options : ChatExportOptions.defaults();
        List<AccountExportData> safeAccounts = accounts != null ? accounts : Collections.emptyList();

        try (StreamingZipSession zip = new StreamingZipSession(out, cfg, exportedAtMs, tz)) {
            for (AccountExportData accData : safeAccounts) {
                if (accData == null || accData.account == null) continue;
                StreamingZipSession.AccountSession accSession = zip.beginAccount(accData.account);
                for (ChatExportData chat : accData.chats) {
                    if (chat == null) continue;
                    zip.writeChat(accSession, chat);
                }
            }
            zip.finish();
        }
    }

    private static final class StreamingZipSession implements AutoCloseable {
        final ZipOutputStream zos;
        final ChatExportOptions options;
        final long exportedAtMs;
        final TimeZone tz;
        final List<AccountZipIndex> manifestIndex = new ArrayList<>();
        final Set<String> usedAccSlugs = new HashSet<>();

        static final class AccountSession {
            final String accSlug;
            final AccountZipIndex index;
            final Set<String> usedChatSlugs = new HashSet<>();

            AccountSession(String accSlug, AccountZipIndex index) {
                this.accSlug = accSlug;
                this.index = index;
            }
        }

        StreamingZipSession(OutputStream out, ChatExportOptions options, long exportedAtMs, TimeZone tz) {
            this.zos = new ZipOutputStream(out);
            this.options = options != null ? options : ChatExportOptions.defaults();
            this.exportedAtMs = exportedAtMs;
            this.tz = tz != null ? tz : TimeZone.getDefault();
        }

        AccountSession beginAccount(AccountMeta meta) {
            String accSlug = uniqueSlug(usedAccSlugs, meta.label, meta.accountIndex);
            AccountZipIndex accIndex = new AccountZipIndex(meta, new ArrayList<>());
            manifestIndex.add(accIndex);
            return new AccountSession(accSlug, accIndex);
        }

        void writeChat(AccountSession acc, ChatExportData chat) throws IOException {
            if (acc == null || chat == null) return;
            String chatSlug = uniqueSlug(acc.usedChatSlugs, chat.title, chat.dialogId);
            String baseDir = "accounts/" + acc.accSlug + "/chats/" + chatSlug + "/";
            String htmlPath = options.format.includesHtml() ? (baseDir + "index.html") : null;
            String jsonPath = options.format.includesJson() ? (baseDir + "messages.json") : null;

            if (htmlPath != null) {
                zos.putNextEntry(new ZipEntry(htmlPath));
                BufferedWriter hw = new BufferedWriter(
                        new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
                ChatHistoryExporter.writeHtml(hw, chat.title, chat.dialogId, chat.messages, tz);
                hw.flush();
                zos.closeEntry();
            }

            if (jsonPath != null) {
                zos.putNextEntry(new ZipEntry(jsonPath));
                BufferedWriter jw = new BufferedWriter(
                        new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
                ChatHistoryExporter.writeJson(jw, chat.title, chat.dialogId, chat.messages, exportedAtMs);
                jw.flush();
                zos.closeEntry();
            }

            acc.index.chats.add(new ChatZipIndex(
                    chat.dialogId, chat.title, chat.category, chat.messages.size(), htmlPath, jsonPath));
        }

        void finish() throws IOException {
            zos.putNextEntry(new ZipEntry("manifest.json"));
            BufferedWriter mw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
            writeManifestJson(mw, manifestIndex, options, exportedAtMs);
            mw.flush();
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("index.html"));
            BufferedWriter iw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
            writeMasterIndexHtml(iw, manifestIndex, options, exportedAtMs, tz);
            iw.flush();
            zos.closeEntry();

            zos.finish();
        }

        @Override
        public void close() throws IOException {
            zos.close();
        }
    }

    private static final class ChatZipIndex {
        final long dialogId;
        final String title;
        final ChatExportOptions.ChatCategory category;
        final int messageCount;
        final String htmlPath;
        final String jsonPath;

        ChatZipIndex(
                long dialogId,
                String title,
                ChatExportOptions.ChatCategory category,
                int messageCount,
                String htmlPath,
                String jsonPath) {
            this.dialogId = dialogId;
            this.title = title;
            this.category = category != null ? category : ChatExportOptions.ChatCategory.GROUPS;
            this.messageCount = messageCount;
            this.htmlPath = htmlPath;
            this.jsonPath = jsonPath;
        }
    }

    private static final class AccountZipIndex {
        final AccountMeta meta;
        final List<ChatZipIndex> chats;

        AccountZipIndex(AccountMeta meta, List<ChatZipIndex> chats) {
            this.meta = meta;
            this.chats = chats;
        }
    }

    private static void writeManifestJson(
            Writer out,
            List<AccountZipIndex> accounts,
            ChatExportOptions options,
            long exportedAtMs) throws IOException {
        ChatExportOptions cfg = options != null ? options : ChatExportOptions.defaults();
        int totalChats = 0;
        int totalMsgs = 0;
        for (AccountZipIndex a : accounts) {
            totalChats += a.chats.size();
            for (ChatZipIndex c : a.chats) totalMsgs += c.messageCount;
        }

        JsonWriter jw = new JsonWriter(out);
        jw.setIndent("  ");
        jw.setHtmlSafe(false);
        jw.beginObject();
        jw.name("format").value(MANIFEST_FORMAT);
        jw.name("version").value(2);
        jw.name("exported_at_ms").value(exportedAtMs);
        jw.name("options").beginObject();
        jw.name("max_per_chat").value(cfg.maxMessagesPerChat);
        jw.name("time_range_days").value(cfg.timeWindow != null
                ? cfg.timeWindow.approxDurationDays(exportedAtMs / 1000L)
                : cfg.timeRange.days);
        int fromSec = cfg.resolveMinDateSec(exportedAtMs / 1000L);
        int toSec = cfg.resolveMaxDateSec();
        if (fromSec > 0) jw.name("from_date_sec").value(fromSec);
        if (toSec > 0) jw.name("to_date_sec").value(toSec);
        jw.name("file_format").value(cfg.format.id);
        jw.name("include_hidden").value(cfg.includeHidden);
        jw.endObject();
        jw.name("account_count").value(accounts.size());
        jw.name("chat_count").value(totalChats);
        jw.name("message_count").value(totalMsgs);
        jw.name("accounts").beginArray();
        for (AccountZipIndex a : accounts) {
            jw.beginObject();
            jw.name("account_index").value(a.meta.accountIndex);
            jw.name("user_id").value(a.meta.userId);
            jw.name("label").value(a.meta.label);
            jw.name("chats").beginArray();
            for (ChatZipIndex c : a.chats) {
                jw.beginObject();
                jw.name("dialog_id").value(c.dialogId);
                jw.name("title").value(c.title);
                jw.name("chat_type").value(c.category.id);
                jw.name("message_count").value(c.messageCount);
                if (c.htmlPath != null) jw.name("html_path").value(c.htmlPath);
                if (c.jsonPath != null) jw.name("json_path").value(c.jsonPath);
                jw.endObject();
            }
            jw.endArray();
            jw.endObject();
        }
        jw.endArray();
        jw.endObject();
        jw.flush();
    }

    private static void writeMasterIndexHtml(
            Writer out,
            List<AccountZipIndex> accounts,
            ChatExportOptions options,
            long exportedAtMs,
            TimeZone tz) throws IOException {
        ChatExportOptions cfg = options != null ? options : ChatExportOptions.defaults();
        int totalChats = 0;
        int totalMsgs = 0;
        for (AccountZipIndex a : accounts) {
            totalChats += a.chats.size();
            for (ChatZipIndex c : a.chats) totalMsgs += c.messageCount;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        fmt.setTimeZone(tz);

        out.write("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">");
        out.write("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">");
        out.write("<title>TeleVip Next Multi-Account Chat Archive</title><style>");
        out.write(":root{color-scheme:light dark;--bg:#f2f4f8;--card:#fff;--fg:#111827;--muted:#6b7280;--accent:#2a85ff;--chip:rgba(42,133,255,.12)}");
        out.write("@media(prefers-color-scheme:dark){:root{--bg:#0e131b;--card:#171f2b;--fg:#f3f4f6;--muted:#9ca3af;--accent:#5ab0ff;--chip:rgba(90,176,255,.16)}}");
        out.write("body{margin:0;font-family:-apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif;background:var(--bg);color:var(--fg)}");
        out.write("header{position:sticky;top:0;background:var(--card);padding:14px 18px;border-bottom:1px solid rgba(128,128,128,.2);display:flex;gap:10px;align-items:center;justify-content:space-between;flex-wrap:wrap;z-index:2}");
        out.write("header h1{margin:0;font-size:18px}header small{color:var(--muted)}");
        out.write(".bar{display:flex;gap:8px;align-items:center;flex-wrap:wrap}");
        out.write("#q{padding:7px 12px;border-radius:10px;border:1px solid rgba(128,128,128,.3);background:var(--bg);color:var(--fg);min-width:200px}");
        out.write(".fbtn{padding:6px 10px;border-radius:9px;border:1px solid rgba(128,128,128,.25);background:transparent;color:var(--fg);font-size:12px;cursor:pointer}");
        out.write(".fbtn.on{background:var(--accent);color:#fff;border-color:var(--accent)}");
        out.write("main{max-width:920px;margin:18px auto;padding:0 12px 48px}");
        out.write(".acc{background:var(--card);border-radius:14px;padding:14px 16px;margin-bottom:16px;box-shadow:0 1px 3px rgba(0,0,0,.06)}");
        out.write(".acc h2{margin:0 0 10px;font-size:15px;color:var(--accent)}");
        out.write(".row{display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-top:1px solid rgba(128,128,128,.15);gap:12px}");
        out.write(".row a{color:var(--fg);text-decoration:none;font-weight:500}.row a:hover{color:var(--accent)}");
        out.write(".tag{display:inline-block;font-size:10px;text-transform:uppercase;letter-spacing:.4px;padding:2px 6px;border-radius:6px;background:var(--chip);color:var(--accent);margin-left:6px}");
        out.write(".meta{color:var(--muted);font-size:12px;white-space:nowrap}");
        out.write("</style></head><body><header><div><h1>TeleVip Next Chat Archive</h1><small>");
        out.write(Integer.toString(accounts.size()));
        out.write(" accounts · ");
        out.write(Integer.toString(totalChats));
        out.write(" chats · ");
        out.write(Integer.toString(totalMsgs));
        out.write(" messages");
        out.write(cfg.isUnlimited() ? " · All cached/chat" : (" · Max " + cfg.maxMessagesPerChat + "/chat"));
        if (cfg.timeWindow != null && !cfg.timeWindow.isAll()) {
            if (cfg.timeWindow.kind == UiTimeRangeSelection.Kind.EXACT_RANGE) {
                out.write(" · " + ChatHistoryExporter.escapeHtml(
                        UiTimeRangeSelection.formatCompactEndpoint(cfg.timeWindow.fromSec)
                                + " -> "
                                + UiTimeRangeSelection.formatCompactEndpoint(cfg.timeWindow.toSec)));
            } else {
                out.write(" · Last " + cfg.timeWindow.approxDurationDays(exportedAtMs / 1000L) + "d");
            }
        } else if (cfg.timeRange.days > 0) {
            out.write(" · Last " + cfg.timeRange.days + "d");
        }
        out.write(" · ");
        out.write(ChatHistoryExporter.escapeHtml(fmt.format(new Date(exportedAtMs))));
        out.write("</small></div><div class=\"bar\">");
        out.write("<button class=\"fbtn on\" data-f=\"all\">All</button>");
        out.write("<button class=\"fbtn\" data-f=\"private\">Private</button>");
        out.write("<button class=\"fbtn\" data-f=\"group\">Groups</button>");
        out.write("<button class=\"fbtn\" data-f=\"channel\">Channels</button>");
        out.write("<button class=\"fbtn\" data-f=\"bot\">Bots</button>");
        out.write("<input id=\"q\" type=\"search\" placeholder=\"Filter chats...\"></div></header><main>");

        for (AccountZipIndex a : accounts) {
            out.write("<section class=\"acc\"><h2>");
            out.write(ChatHistoryExporter.escapeHtml(a.meta.label));
            out.write(" (");
            out.write(Integer.toString(a.chats.size()));
            out.write(")</h2>");
            for (ChatZipIndex c : a.chats) {
                String href = c.htmlPath != null ? c.htmlPath : (c.jsonPath != null ? c.jsonPath : "#");
                out.write("<div class=\"row\" data-cat=\"");
                out.write(ChatHistoryExporter.escapeHtml(c.category.id));
                out.write("\"><div><a href=\"");
                out.write(ChatHistoryExporter.escapeHtml(href));
                out.write("\">");
                out.write(ChatHistoryExporter.escapeHtml(c.title));
                out.write("</a><span class=\"tag\">");
                out.write(ChatHistoryExporter.escapeHtml(c.category.id));
                out.write("</span></div><span class=\"meta\">");
                out.write(Integer.toString(c.messageCount));
                out.write(" msgs · ID ");
                out.write(Long.toString(c.dialogId));
                out.write("</span></div>");
            }
            out.write("</section>");
        }

        out.write("</main><script>");
        out.write("var cat='all',q='';function apply(){");
        out.write("document.querySelectorAll('.acc').forEach(function(sec){var vis=0;");
        out.write("sec.querySelectorAll('.row').forEach(function(el){");
        out.write("var ok=(cat==='all'||el.getAttribute('data-cat')===cat)&&(!q||el.textContent.toLowerCase().indexOf(q)!==-1);");
        out.write("el.style.display=ok?'':'none';if(ok)vis++;});");
        out.write("sec.style.display=vis>0?'':'none';});}");
        out.write("document.getElementById('q').addEventListener('input',function(e){q=e.target.value.toLowerCase();apply();});");
        out.write("document.querySelectorAll('.fbtn').forEach(function(b){b.addEventListener('click',function(){");
        out.write("document.querySelectorAll('.fbtn').forEach(function(x){x.classList.remove('on');});");
        out.write("b.classList.add('on');cat=b.getAttribute('data-f');apply();});});");
        out.write("</script></body></html>");
        out.flush();
    }

    // -------------------------------------------------------------------------
    // Runtime account & dialog enumeration + interactive sheet
    // -------------------------------------------------------------------------

    public static List<AccountMeta> collectActiveAccounts() {
        List<AccountMeta> out = new ArrayList<>();
        int max = UserConfig.getMaxAccountCount();
        for (int acc = 0; acc < max; acc++) {
            try {
                UserConfig uc = UserConfig.getInstance(acc);
                if (uc == null || uc.get_UserConfig() == null) continue;
                long uid = uc.getClientUserId();
                if (uid <= 0L) continue;
                String name = ChatHistoryExporter.resolveDialogTitle(acc, uid);
                String label = (name != null && !name.startsWith("Chat_"))
                        ? name
                        : ("Account " + acc + " (" + uid + ")");
                out.add(new AccountMeta(acc, uid, label));
            } catch (Throwable ignored) {}
        }
        return out;
    }

    private static List<Long> queryLocalDialogIds(int account) {
        MessagesStorage ms = MessagesStorage.getInstance(account);
        if (ms == null) return Collections.emptyList();
        DispatchQueue queue = ms.getStorageQueue();
        if (queue == null) return Collections.emptyList();

        final Set<Long> seen = new LinkedHashSet<>();
        final CountDownLatch latch = new CountDownLatch(1);
        queue.postRunnable(() -> {
            SQLiteCursor cursor = null;
            try {
                SQLiteDatabase db = ms.getDatabase();
                if (db != null) {
                    cursor = db.queryFinalized("SELECT did FROM dialogs ORDER BY date DESC", new Object[]{});
                    if (cursor != null) {
                        while (cursor.next()) {
                            long did = cursor.longValue(0);
                            if (did != 0L) seen.add(did);
                        }
                    }
                }
            } catch (Throwable t) {
                Logger.e(t);
            } finally {
                if (cursor != null) {
                    try { cursor.dispose(); } catch (Throwable ignored) {}
                }
                latch.countDown();
            }
        });
        try {
            latch.await(QUERY_TIMEOUT_SEC, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return new ArrayList<>(seen);
    }

    private static List<CatalogDialog> collectAccountCatalog(List<AccountMeta> accounts) {
        if (accounts == null || accounts.isEmpty()) return Collections.emptyList();
        List<CatalogDialog> all = new ArrayList<>();
        for (AccountMeta meta : accounts) {
            if (meta == null) continue;
            List<Long> dialogIds = queryLocalDialogIds(meta.accountIndex);
            for (Long didObj : dialogIds) {
                if (didObj == null || didObj == 0L) continue;
                long did = didObj;
                boolean encrypted = PrivacyContext.isEncryptedDialog(did);
                boolean hidden = !encrypted && PrivacyContext.isHiddenDialog(meta.accountIndex, did);
                ChatExportOptions.ChatCategory category = encrypted
                        ? ChatExportOptions.ChatCategory.PRIVATE
                        : ChatExportOptions.classifyDialog(meta.accountIndex, did);
                all.add(new CatalogDialog(meta.accountIndex, did, category, hidden, encrypted));
            }
        }
        return all;
    }

    public static void showFullExportSheet(Context ctx) {
        final Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        final List<AccountMeta> activeAccounts = collectActiveAccounts();
        if (activeAccounts.isEmpty()) {
            Toast.makeText(activity, Translator.get(Keys.FullExportEmpty), Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            final UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            final Typeface mediumTf = AndroidHelpers.mediumTypeface();
            final boolean rtl = Translator.isRtl();

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.FullExport),
                    Translator.get(Keys.FullExportDesc),
                    0.88f, 680);
            sheet.enableKeyboardInsets();
            final UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);

            final Set<Integer> selectedAccounts = new LinkedHashSet<>();
            for (AccountMeta acc : activeAccounts) {
                selectedAccounts.add(acc.accountIndex);
            }
            final int[] categoryMask = {ChatExportOptions.CATEGORY_ALL};
            final FilterMode[] filterMode = {FilterMode.BY_CATEGORY};
            final Map<Integer, LinkedHashMap<Long, String>> specificChatsByAcc = new LinkedHashMap<>();
            final int[] limitHolder = {ChatExportOptions.DEFAULT_PER_CHAT_LIMIT};
            final UiTimeRangeSelection[] windowHolder = {UiTimeRangeSelection.all()};
            final ExportFormat[] formatHolder = {ExportFormat.HTML_AND_JSON};
            final boolean[] includeHidden = {false};
            final AtomicReference<List<CatalogDialog>> catalogRef = new AtomicReference<>(null);

            final TextView startBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.FullExportAction),
                    UiSheetComponents.BUTTON_PRIMARY);
            final TextView cancelBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.Cancel),
                    UiSheetComponents.BUTTON_DANGER);
            cancelBtn.setVisibility(View.GONE);

            final TextView statusTv = createPreviewBanner(activity, p);
            final AtomicBoolean running = new AtomicBoolean(false);
            final AtomicBoolean cancelled = new AtomicBoolean(false);

            final Runnable syncPreview = () -> {
                if (running.get()) return;
                ChatExportOptions opts = buildOptionsFromState(
                        categoryMask[0], filterMode[0], specificChatsByAcc,
                        limitHolder[0], windowHolder[0], formatHolder[0], includeHidden[0]);
                if (!opts.hasValidDialogScope()) {
                    statusTv.setText(Translator.get(Keys.FullExportPreviewNone));
                    statusTv.setTextColor(p.tokens.dangerRed);
                    startBtn.setEnabled(false);
                    startBtn.setAlpha(0.45f);
                    return;
                }
                startBtn.setEnabled(true);
                startBtn.setAlpha(1f);
                List<CatalogDialog> cat = catalogRef.get();
                if (cat == null) {
                    statusTv.setText(Translator.get(Keys.FullExportPreviewCounting));
                    statusTv.setTextColor(p.textSecondary);
                    return;
                }
                int matched = filterDialogs(cat, selectedAccounts, opts).size();
                statusTv.setText(Translator.get(
                        Keys.FullExportPreviewReady,
                        matched,
                        ChatExportSheetUi.formatLimitShort(opts.maxMessagesPerChat),
                        ChatExportSheetUi.formatTimeWindowLabel(opts.timeWindow),
                        ChatExportSheetUi.formatFormatLabel(opts.format)));
                statusTv.setTextColor(p.tokens.accentText);
            };

            // Card 1: Scope (Accounts, Chat categories / specific picker, Vault hidden chats)
            LinearLayout scopeCard = UiSheetComponents.createCard(activity, p);
            addAccountsSection(activity, p, mediumTf, rtl, scopeCard, activeAccounts, selectedAccounts, syncPreview);
            ui.bind(scopeCard.getChildAt(scopeCard.getChildCount() - 1), OPT_SCOPE);
            addChatScopeSection(
                    activity, sheet, p, mediumTf, rtl, scopeCard,
                    activeAccounts, selectedAccounts, categoryMask, filterMode, specificChatsByAcc, syncPreview);
            ui.bind(scopeCard.getChildAt(scopeCard.getChildCount() - 1), OPT_CHAT_SCOPE);

            final boolean anyHidden = hasAnyHiddenChats(activeAccounts);
            if (anyHidden) {
                ui.toggle(
                        scopeCard,
                        OPT_INCLUDE_HIDDEN,
                        () -> includeHidden[0],
                        v -> {
                            includeHidden[0] = v;
                            syncPreview.run();
                        },
                        null,
                        true);
            }
            sheet.content.addView(scopeCard, UiSheetComponents.matchWrap());

            // Card 2: Limits, time range, output format
            LinearLayout exportCard = UiSheetComponents.createCard(activity, p);
            ChatExportSheetUi.addLimitSection(
                    activity, p, mediumTf, rtl, exportCard,
                    Translator.get(Keys.FullExportLimitLabel),
                    Translator.get(Keys.FullExportLimitDesc),
                    limitHolder,
                    syncPreview,
                    false);
            ui.bind(exportCard.getChildAt(exportCard.getChildCount() - 1), OPT_LIMIT);
            ChatExportSheetUi.addTimeWindowSection(
                    activity, p, mediumTf, rtl, exportCard,
                    windowHolder,
                    syncPreview,
                    true);
            ui.bind(exportCard.getChildAt(exportCard.getChildCount() - 1), OPT_TIME_RANGE);
            ChatExportSheetUi.addFormatSection(
                    activity, p, mediumTf, rtl, exportCard,
                    formatHolder,
                    syncPreview,
                    true);
            ui.bind(exportCard.getChildAt(exportCard.getChildCount() - 1), OPT_FORMAT);
            sheet.content.addView(exportCard, UiSheetComponents.topMarginLp(activity, 10));

            sheet.content.addView(statusTv, UiSheetComponents.topMarginLp(activity, 10));

            final Runnable startWorker = () -> {
                if (!running.compareAndSet(false, true)) return;
                cancelled.set(false);
                startBtn.setVisibility(View.GONE);
                cancelBtn.setVisibility(View.VISIBLE);
                cancelBtn.setEnabled(true);
                statusTv.setTextColor(p.textSecondary);
                statusTv.setText(Translator.get(Keys.ExportChatHistoryWorking));

                final List<AccountMeta> chosenAccounts = new ArrayList<>();
                for (AccountMeta a : activeAccounts) {
                    if (selectedAccounts.contains(a.accountIndex)) {
                        chosenAccounts.add(a);
                    }
                }
                final ChatExportOptions options = buildOptionsFromState(
                        categoryMask[0], filterMode[0], specificChatsByAcc,
                        limitHolder[0], windowHolder[0], formatHolder[0], includeHidden[0]);
                final Context appCtx = activity.getApplicationContext();

                Thread worker = new Thread(() -> runFullExportWorker(
                        activity, appCtx, sheet, statusTv, startBtn, cancelBtn,
                        running, cancelled, chosenAccounts, catalogRef.get(), options),
                        "TeleVipNext-FullExport");
                worker.setDaemon(true);
                worker.start();
            };

            startBtn.setOnClickListener(v -> {
                if (running.get() || !startBtn.isEnabled()) return;
                if (includeHidden[0] && anyHidden) {
                    HiddenChatsAuth.promptUnlock(activity, false, decoy -> {
                        if (!decoy) startWorker.run();
                    });
                } else {
                    startWorker.run();
                }
            });
            ui.bind(startBtn, OPT_ACTION);

            cancelBtn.setOnClickListener(v -> {
                cancelled.set(true);
                cancelBtn.setEnabled(false);
            });

            sheet.content.addView(startBtn, UiSheetComponents.topMarginLp(activity, 10));
            sheet.content.addView(cancelBtn, UiSheetComponents.topMarginLp(activity, 10));
            if (sheet.dialog != null) {
                sheet.dialog.setOnDismissListener(d -> {
                    if (running.get()) {
                        cancelled.set(true);
                    }
                });
            }
            syncPreview.run();

            Thread preloader = new Thread(() -> {
                List<CatalogDialog> loaded = collectAccountCatalog(activeAccounts);
                catalogRef.set(loaded);
                MainThread.post(() -> {
                    if (!activity.isFinishing()) syncPreview.run();
                });
            }, "TeleVipNext-FullExportScan");
            preloader.setDaemon(true);
            preloader.start();

            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static TextView createPreviewBanner(Context ctx, UiDesign.Palette p) {
        TextView tv = new TextView(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(
                UiSheetComponents.dp(ctx, 14),
                UiSheetComponents.dp(ctx, 10),
                UiSheetComponents.dp(ctx, 14),
                UiSheetComponents.dp(ctx, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiSheetComponents.dp(ctx, p.usesFloatingChrome ? 13f : 10f));
        bg.setColor(p.accentSoft);
        tv.setBackground(bg);
        return tv;
    }

    private static ChatExportOptions buildOptionsFromState(
            int categoryMask,
            FilterMode filterMode,
            Map<Integer, LinkedHashMap<Long, String>> specificChatsByAcc,
            int maxPerChat,
            UiTimeRangeSelection timeWindow,
            ExportFormat format,
            boolean includeHidden) {
        ChatExportOptions.Builder b = ChatExportOptions.builder()
                .chatCategoryMask(categoryMask)
                .filterMode(filterMode)
                .maxMessagesPerChat(maxPerChat)
                .timeWindow(timeWindow)
                .format(format)
                .includeHidden(includeHidden);
        for (Map.Entry<Integer, LinkedHashMap<Long, String>> e : specificChatsByAcc.entrySet()) {
            if (e.getValue() != null && !e.getValue().isEmpty()) {
                b.specificDialogsForAccount(e.getKey(), e.getValue().keySet());
            }
        }
        return b.build();
    }

    private static void addAccountsSection(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            List<AccountMeta> activeAccounts,
            Set<Integer> selectedAccounts,
            Runnable onChanged) {
        LinearLayout box = ChatExportSheetUi.createSectionBox(activity, false, card, p);
        ChatExportSheetUi.addSectionTitleAndHint(
                activity, p, mediumTf, rtl, box,
                Translator.get(Keys.FullExportScopeLabel),
                activeAccounts.size() == 1
                        ? Translator.get(Keys.FullExportSingleAccount, activeAccounts.get(0).label)
                        : null);
        if (activeAccounts.size() <= 1) return;

        UiWrapFlowLayout flow = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        LinearLayout.LayoutParams fLp = UiSheetComponents.matchWrap();
        fLp.topMargin = UiSheetComponents.dp(activity, 8);
        box.addView(flow, fLp);

        final TextView allChip = ChatExportSheetUi.makeChip(
                activity, p, mediumTf, Translator.get(Keys.FullExportScopeAllAccounts, activeAccounts.size()));
        final TextView[] accChips = new TextView[activeAccounts.size()];

        final Runnable sync = () -> {
            boolean allSelected = selectedAccounts.size() == activeAccounts.size();
            ChatExportSheetUi.styleChip(activity, p, allChip, allSelected);
            for (int i = 0; i < activeAccounts.size(); i++) {
                boolean active = selectedAccounts.contains(activeAccounts.get(i).accountIndex);
                ChatExportSheetUi.styleChip(activity, p, accChips[i], active && !allSelected);
            }
        };

        allChip.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            for (AccountMeta a : activeAccounts) selectedAccounts.add(a.accountIndex);
            sync.run();
            onChanged.run();
        });
        flow.addView(allChip);

        for (int i = 0; i < activeAccounts.size(); i++) {
            final AccountMeta meta = activeAccounts.get(i);
            TextView chip = ChatExportSheetUi.makeChip(activity, p, mediumTf, meta.label);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (selectedAccounts.size() == activeAccounts.size()) {
                    selectedAccounts.clear();
                    selectedAccounts.add(meta.accountIndex);
                } else if (selectedAccounts.contains(meta.accountIndex)) {
                    if (selectedAccounts.size() > 1) {
                        selectedAccounts.remove(meta.accountIndex);
                    }
                } else {
                    selectedAccounts.add(meta.accountIndex);
                }
                sync.run();
                onChanged.run();
            });
            accChips[i] = chip;
            flow.addView(chip);
        }
        sync.run();
    }

    private static void addChatScopeSection(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            LinearLayout card,
            List<AccountMeta> activeAccounts,
            Set<Integer> selectedAccounts,
            int[] categoryMask,
            FilterMode[] filterMode,
            Map<Integer, LinkedHashMap<Long, String>> specificChatsByAcc,
            Runnable onChanged) {
        LinearLayout box = ChatExportSheetUi.createSectionBox(activity, true, card, p);
        ChatExportSheetUi.addSectionTitleAndHint(
                activity, p, mediumTf, rtl, box,
                Translator.get(Keys.FullExportChatScopeLabel),
                Translator.get(Keys.FullExportChatScopeDesc));

        final ChatCategory[] categories = {
                ChatCategory.PRIVATE,
                ChatCategory.GROUPS,
                ChatCategory.CHANNELS,
                ChatCategory.BOTS
        };
        final String[] catLabels = {
                Translator.get(Keys.FilterScopePrivate),
                Translator.get(Keys.FilterScopeGroups),
                Translator.get(Keys.FilterScopeChannels),
                Translator.get(Keys.FullExportTypeBots)
        };

        UiWrapFlowLayout catFlow = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        LinearLayout.LayoutParams catLp = UiSheetComponents.matchWrap();
        catLp.topMargin = UiSheetComponents.dp(activity, 8);
        box.addView(catFlow, catLp);

        final TextView[] catChips = new TextView[categories.length];
        final UiWrapFlowLayout pickedFlow = new UiWrapFlowLayout(activity, 6f, 6f, rtl);
        LinearLayout.LayoutParams pLp = UiSheetComponents.matchWrap();
        pLp.topMargin = UiSheetComponents.dp(activity, 8);
        box.addView(pickedFlow, pLp);

        final Runnable[] syncAll = new Runnable[1];
        syncAll[0] = () -> {
            int totalSpecific = 0;
            for (LinkedHashMap<Long, String> m : specificChatsByAcc.values()) {
                totalSpecific += m.size();
            }
            if (totalSpecific == 0) {
                filterMode[0] = FilterMode.BY_CATEGORY;
            }
            boolean isByCat = (filterMode[0] == FilterMode.BY_CATEGORY);
            for (int i = 0; i < categories.length; i++) {
                boolean active = isByCat && ((categoryMask[0] & categories[i].bit) != 0);
                ChatExportSheetUi.styleChip(activity, p, catChips[i], active);
            }

            pickedFlow.removeAllViews();
            String pickLabel = totalSpecific > 0
                    ? Translator.get(Keys.FullExportPickChatsCount, totalSpecific)
                    : Translator.get(Keys.FullExportPickChats);
            TextView pickBtn = ChatExportSheetUi.makeChip(activity, p, mediumTf, pickLabel);
            ChatExportSheetUi.styleChip(activity, p, pickBtn, !isByCat && totalSpecific > 0);
            pickBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                openSpecificChatPicker(activity, sheet, p, mediumTf, rtl, activeAccounts, selectedAccounts,
                        specificChatsByAcc, () -> {
                            int countNow = 0;
                            for (LinkedHashMap<Long, String> m : specificChatsByAcc.values()) countNow += m.size();
                            if (countNow > 0) filterMode[0] = FilterMode.SPECIFIC_CHATS;
                            syncAll[0].run();
                            onChanged.run();
                        });
            });
            pickedFlow.addView(pickBtn);

            if (!isByCat && totalSpecific > 0) {
                TextView resetBtn = ChatExportSheetUi.makeChip(
                        activity, p, mediumTf, Translator.get(Keys.FullExportUseTypeFilters));
                resetBtn.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    specificChatsByAcc.clear();
                    filterMode[0] = FilterMode.BY_CATEGORY;
                    if (categoryMask[0] == 0) categoryMask[0] = ChatExportOptions.CATEGORY_ALL;
                    syncAll[0].run();
                    onChanged.run();
                });
                pickedFlow.addView(resetBtn);

                for (final Map.Entry<Integer, LinkedHashMap<Long, String>> accEntry : specificChatsByAcc.entrySet()) {
                    final int accIdx = accEntry.getKey();
                    for (final Map.Entry<Long, String> chatEntry : new ArrayList<>(accEntry.getValue().entrySet())) {
                        final long did = chatEntry.getKey();
                        TextView tag = ChatExportSheetUi.makeChip(
                                activity, p, mediumTf, chatEntry.getValue() + "  \u00D7");
                        tag.setOnClickListener(v -> {
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            LinkedHashMap<Long, String> map = specificChatsByAcc.get(accIdx);
                            if (map != null) map.remove(did);
                            syncAll[0].run();
                            onChanged.run();
                        });
                        pickedFlow.addView(tag);
                    }
                }
            }
        };

        for (int i = 0; i < categories.length; i++) {
            final int bit = categories[i].bit;
            TextView chip = ChatExportSheetUi.makeChip(activity, p, mediumTf, catLabels[i]);
            chip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (filterMode[0] != FilterMode.BY_CATEGORY) {
                    filterMode[0] = FilterMode.BY_CATEGORY;
                    categoryMask[0] |= bit;
                } else {
                    categoryMask[0] ^= bit;
                }
                syncAll[0].run();
                onChanged.run();
            });
            catChips[i] = chip;
            catFlow.addView(chip);
        }
        syncAll[0].run();
    }

    private static void openSpecificChatPicker(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            boolean rtl,
            List<AccountMeta> activeAccounts,
            Set<Integer> selectedAccounts,
            Map<Integer, LinkedHashMap<Long, String>> specificChatsByAcc,
            Runnable onUpdated) {
        List<AccountMeta> candidates = new ArrayList<>();
        for (AccountMeta a : activeAccounts) {
            if (selectedAccounts.contains(a.accountIndex)) candidates.add(a);
        }
        if (candidates.isEmpty()) candidates.addAll(activeAccounts);

        if (candidates.size() == 1) {
            int acc = candidates.get(0).accountIndex;
            LinkedHashMap<Long, String> map = specificChatsByAcc.computeIfAbsent(acc, k -> new LinkedHashMap<>());
            UiChatPickerPage.open(activity, sheet, p, mediumTf, rtl, acc,
                    Translator.get(Keys.FilterPickChatsTitle),
                    UiChatPickerPage.forMap(map),
                    onUpdated);
            return;
        }

        LinearLayout pickerList = new LinearLayout(activity);
        pickerList.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] dlgHolder = new Dialog[1];
        for (int i = 0; i < candidates.size(); i++) {
            final AccountMeta acc = candidates.get(i);
            LinkedHashMap<Long, String> existing = specificChatsByAcc.get(acc.accountIndex);
            int pickedCount = existing != null ? existing.size() : 0;
            String label = pickedCount > 0 ? (acc.label + " (" + pickedCount + ")") : acc.label;
            UiSheetComponents.addActionRow(
                    activity, p, mediumTf, rtl, pickerList,
                    label, p.textPrimary, i > 0, () -> {
                        if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                        LinkedHashMap<Long, String> map = specificChatsByAcc.computeIfAbsent(
                                acc.accountIndex, k -> new LinkedHashMap<>());
                        UiChatPickerPage.open(activity, sheet, p, mediumTf, rtl, acc.accountIndex,
                                Translator.get(Keys.FilterPickChatsTitle) + " · " + acc.label,
                                UiChatPickerPage.forMap(map),
                                onUpdated);
                    });
        }
        dlgHolder[0] = new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.FullExportPickAccountTitle))
                .setView(pickerList)
                .setNegativeButton(Translator.get(Keys.Cancel), null)
                .show();
    }

    static boolean shouldSkipDialogInExport(int account, long dialogId, boolean allowHidden) {
        if (dialogId == 0L) return true;
        if (PrivacyContext.isEncryptedDialog(dialogId)) return true;
        return !allowHidden && PrivacyContext.isHiddenDialog(account, dialogId);
    }

    private static boolean hasAnyHiddenChats(List<AccountMeta> accounts) {
        if (!HiddenChatsConfig.isEnabled() || accounts == null) return false;
        for (AccountMeta a : accounts) {
            if (a != null && HiddenChatsConfig.hasAnyHiddenInAccount(a.accountIndex)) {
                return true;
            }
        }
        return false;
    }

    private static void runFullExportWorker(
            Activity activity,
            Context appCtx,
            UiBottomSheet sheet,
            TextView statusTv,
            TextView startBtn,
            TextView cancelBtn,
            AtomicBoolean running,
            AtomicBoolean cancelled,
            List<AccountMeta> accounts,
            List<CatalogDialog> preloadedCatalog,
            ChatExportOptions options) {
        File tmpZip = null;
        StreamingZipSession zip = null;
        try {
            final long nowMs = System.currentTimeMillis();
            final long nowSec = nowMs / 1000L;
            final TimeZone tz = MessageTimeConfig.resolveTimeZone();
            final ChatExportOptions cfg = options != null ? options : ChatExportOptions.defaults();
            final List<CatalogDialog> catalog = preloadedCatalog != null
                    ? preloadedCatalog
                    : collectAccountCatalog(accounts);
            final Set<Integer> accIds = new LinkedHashSet<>();
            for (AccountMeta a : accounts) {
                if (a != null) accIds.add(a.accountIndex);
            }
            final List<CatalogDialog> matched = filterDialogs(catalog, accIds, cfg);
            int totalChats = 0;

            for (int ai = 0; ai < accounts.size() && !cancelled.get(); ai++) {
                AccountMeta meta = accounts.get(ai);
                List<CatalogDialog> accDialogs = new ArrayList<>();
                for (CatalogDialog d : matched) {
                    if (d.accountIndex == meta.accountIndex) accDialogs.add(d);
                }
                StreamingZipSession.AccountSession accSession = null;

                for (int ci = 0; ci < accDialogs.size() && !cancelled.get(); ci++) {
                    CatalogDialog d = accDialogs.get(ci);
                    final int accPos = ai + 1;
                    final int accTotal = accounts.size();
                    final int chatPos = ci + 1;
                    final int chatTotal = accDialogs.size();
                    MainThread.post(() -> {
                        if (!activity.isFinishing()) {
                            statusTv.setText(Translator.get(
                                    Keys.FullExportProgress, accPos, accTotal, chatPos, chatTotal));
                        }
                    });

                    List<ChatHistoryExporter.ExportedMessage> msgs = ChatHistoryExporter.readLocalDialogMessages(
                            meta.accountIndex, d.dialogId, 0L, cfg, nowSec, cancelled);
                    if (!msgs.isEmpty() && !cancelled.get()) {
                        if (zip == null) {
                            File baseDir = appCtx.getCacheDir();
                            if (baseDir == null) baseDir = appCtx.getFilesDir();
                            tmpZip = File.createTempFile("televip_full_export_", ".zip", baseDir);
                            zip = new StreamingZipSession(
                                    new BufferedOutputStream(new FileOutputStream(tmpZip)), cfg, nowMs, tz);
                        }
                        if (accSession == null) {
                            accSession = zip.beginAccount(meta);
                        }
                        String title = ChatHistoryExporter.resolveDialogTitle(meta.accountIndex, d.dialogId);
                        zip.writeChat(accSession, new ChatExportData(d.dialogId, title, d.category, msgs));
                        totalChats++;
                    }
                }
            }

            if (cancelled.get()) {
                MainThread.post(() -> {
                    running.set(false);
                    if (!activity.isFinishing()) {
                        Toast.makeText(activity, Translator.get(Keys.FullExportCancelled), Toast.LENGTH_SHORT).show();
                        sheet.dismiss();
                    }
                });
                return;
            }

            if (totalChats == 0 || zip == null) {
                MainThread.post(() -> {
                    running.set(false);
                    startBtn.setVisibility(View.VISIBLE);
                    cancelBtn.setVisibility(View.GONE);
                    statusTv.setText(Translator.get(Keys.FullExportEmpty));
                });
                return;
            }

            zip.finish();
            zip.close();
            zip = null;

            final String fileName = buildFullArchiveFileName(nowMs);
            DownloadsFileWriter.WriteResult<Void> res = DownloadsFileWriter.writeFile(
                    appCtx, fileName, "application/zip", Environment.DIRECTORY_DOWNLOADS, tmpZip);

            final String savedPath = res != null ? res.displayPath : null;
            final int exportedChatCount = totalChats;
            MainThread.post(() -> {
                running.set(false);
                if (!activity.isFinishing()) {
                    if (savedPath != null) {
                        Toast.makeText(
                                activity,
                                Translator.get(Keys.FullExportSuccess, exportedChatCount, savedPath),
                                Toast.LENGTH_LONG).show();
                        sheet.dismiss();
                    } else {
                        startBtn.setVisibility(View.VISIBLE);
                        cancelBtn.setVisibility(View.GONE);
                        statusTv.setText(Translator.get(Keys.FullExportFailed));
                    }
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
            MainThread.post(() -> {
                running.set(false);
                if (!activity.isFinishing()) {
                    startBtn.setVisibility(View.VISIBLE);
                    cancelBtn.setVisibility(View.GONE);
                    statusTv.setText(Translator.get(Keys.FullExportFailed));
                }
            });
        } finally {
            if (zip != null) {
                try { zip.close(); } catch (Throwable ignored) {}
            }
            if (tmpZip != null && tmpZip.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmpZip.delete();
            }
        }
    }
}
