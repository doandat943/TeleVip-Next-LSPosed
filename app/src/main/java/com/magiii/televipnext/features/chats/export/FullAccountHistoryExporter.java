package com.magiii.televipnext.features.chats.export;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Environment;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.gson.stream.JsonWriter;
import com.magiii.televipnext.core.privacy.PrivacyContext;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsAuth;
import com.magiii.televipnext.features.hiddenchats.HiddenChatsConfig;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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
        public final List<ChatHistoryExporter.ExportedMessage> messages;

        public ChatExportData(long dialogId, String title, List<ChatHistoryExporter.ExportedMessage> messages) {
            this.dialogId = dialogId;
            this.title = title != null && !title.isEmpty() ? title : ("Chat " + dialogId);
            this.messages = messages != null ? messages : Collections.emptyList();
        }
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
        TimeZone tz = timeZone != null ? timeZone : TimeZone.getDefault();
        List<AccountExportData> safeAccounts = accounts != null ? accounts : Collections.emptyList();

        try (StreamingZipSession zip = new StreamingZipSession(out, exportedAtMs, tz)) {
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

        StreamingZipSession(OutputStream out, long exportedAtMs, TimeZone tz) {
            this.zos = new ZipOutputStream(out);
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
            String htmlPath = baseDir + "index.html";
            String jsonPath = baseDir + "messages.json";

            zos.putNextEntry(new ZipEntry(htmlPath));
            BufferedWriter hw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
            ChatHistoryExporter.writeHtml(hw, chat.title, chat.dialogId, chat.messages, tz);
            hw.flush();
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry(jsonPath));
            BufferedWriter jw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
            ChatHistoryExporter.writeJson(jw, chat.title, chat.dialogId, chat.messages, exportedAtMs);
            jw.flush();
            zos.closeEntry();

            acc.index.chats.add(new ChatZipIndex(
                    chat.dialogId, chat.title, chat.messages.size(), htmlPath, jsonPath));
        }

        void finish() throws IOException {
            zos.putNextEntry(new ZipEntry("manifest.json"));
            BufferedWriter mw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
            writeManifestJson(mw, manifestIndex, exportedAtMs);
            mw.flush();
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("index.html"));
            BufferedWriter iw = new BufferedWriter(
                    new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
            writeMasterIndexHtml(iw, manifestIndex, exportedAtMs, tz);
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
        final int messageCount;
        final String htmlPath;
        final String jsonPath;

        ChatZipIndex(long dialogId, String title, int messageCount, String htmlPath, String jsonPath) {
            this.dialogId = dialogId;
            this.title = title;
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
            Writer out, List<AccountZipIndex> accounts, long exportedAtMs) throws IOException {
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
        jw.name("version").value(1);
        jw.name("exported_at_ms").value(exportedAtMs);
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
                jw.name("message_count").value(c.messageCount);
                jw.name("html_path").value(c.htmlPath);
                jw.name("json_path").value(c.jsonPath);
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
            Writer out, List<AccountZipIndex> accounts, long exportedAtMs, TimeZone tz) throws IOException {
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
        out.write(":root{color-scheme:light dark;--bg:#f2f4f8;--card:#fff;--fg:#111827;--muted:#6b7280;--accent:#2a85ff}");
        out.write("@media(prefers-color-scheme:dark){:root{--bg:#0e131b;--card:#171f2b;--fg:#f3f4f6;--muted:#9ca3af;--accent:#5ab0ff}}");
        out.write("body{margin:0;font-family:-apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif;background:var(--bg);color:var(--fg)}");
        out.write("header{position:sticky;top:0;background:var(--card);padding:14px 18px;border-bottom:1px solid rgba(128,128,128,.2);display:flex;gap:12px;align-items:center;justify-content:space-between;flex-wrap:wrap}");
        out.write("header h1{margin:0;font-size:18px}header small{color:var(--muted)}");
        out.write("#q{padding:7px 12px;border-radius:10px;border:1px solid rgba(128,128,128,.3);background:var(--bg);color:var(--fg);min-width:210px}");
        out.write("main{max-width:920px;margin:18px auto;padding:0 12px 48px}");
        out.write(".acc{background:var(--card);border-radius:14px;padding:14px 16px;margin-bottom:16px;box-shadow:0 1px 3px rgba(0,0,0,.06)}");
        out.write(".acc h2{margin:0 0 10px;font-size:15px;color:var(--accent)}");
        out.write(".row{display:flex;justify-content:space-between;align-items:center;padding:8px 0;border-top:1px solid rgba(128,128,128,.15);gap:12px}");
        out.write(".row a{color:var(--fg);text-decoration:none;font-weight:500}.row a:hover{color:var(--accent)}");
        out.write(".meta{color:var(--muted);font-size:12px;white-space:nowrap}");
        out.write("</style></head><body><header><div><h1>TeleVip Next Chat Archive</h1><small>");
        out.write(Integer.toString(accounts.size()));
        out.write(" accounts · ");
        out.write(Integer.toString(totalChats));
        out.write(" chats · ");
        out.write(Integer.toString(totalMsgs));
        out.write(" messages · ");
        out.write(ChatHistoryExporter.escapeHtml(fmt.format(new Date(exportedAtMs))));
        out.write("</small></div><input id=\"q\" type=\"search\" placeholder=\"Filter chats...\"></header><main>");

        for (AccountZipIndex a : accounts) {
            out.write("<section class=\"acc\"><h2>");
            out.write(ChatHistoryExporter.escapeHtml(a.meta.label));
            out.write(" (");
            out.write(Integer.toString(a.chats.size()));
            out.write(")</h2>");
            for (ChatZipIndex c : a.chats) {
                out.write("<div class=\"row\"><a href=\"");
                out.write(ChatHistoryExporter.escapeHtml(c.htmlPath));
                out.write("\">");
                out.write(ChatHistoryExporter.escapeHtml(c.title));
                out.write("</a><span class=\"meta\">");
                out.write(Integer.toString(c.messageCount));
                out.write(" msgs · ID ");
                out.write(Long.toString(c.dialogId));
                out.write("</span></div>");
            }
            out.write("</section>");
        }

        out.write("</main><script>");
        out.write("document.getElementById('q').addEventListener('input',function(e){");
        out.write("var s=e.target.value.toLowerCase();");
        out.write("document.querySelectorAll('.row').forEach(function(el){");
        out.write("el.style.display=!s||el.textContent.toLowerCase().indexOf(s)!==-1?'':'none';");
        out.write("});});</script></body></html>");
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
            final int currentAcc = UserConfig.getSelectedAccount();

            final UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf,
                    Translator.get(Keys.FullExportTitle),
                    Translator.get(Keys.FullExportSubtitle),
                    0.78f, 560);

            LinearLayout optionsCard = UiSheetComponents.createCard(activity, p);
            final int[] scopeIdx = {0}; // 0 = all active accounts, 1 = current account
            final int[] limitIdx = {2}; // default: 2,000 per chat
            final boolean[] includeHidden = {false};

            if (activeAccounts.size() > 1) {
                String[] scopes = {
                        Translator.get(Keys.FullExportScopeAllAccounts, activeAccounts.size()),
                        Translator.get(Keys.FullExportScopeCurrentAccount)
                };
                UiSheetComponents.addChipSelectorRow(
                        activity, p, mediumTf, rtl, optionsCard,
                        Translator.get(Keys.FullExportScopeLabel),
                        scopes,
                        () -> scopeIdx[0],
                        idx -> scopeIdx[0] = idx,
                        false);
            }

            String[] limits = {
                    "100", "500", "2,000", Translator.get(Keys.ExportChatHistoryLimitAll)
            };
            UiSheetComponents.addChipSelectorRow(
                    activity, p, mediumTf, rtl, optionsCard,
                    Translator.get(Keys.ExportChatHistoryLimitLabel),
                    limits,
                    () -> limitIdx[0],
                    idx -> limitIdx[0] = idx,
                    activeAccounts.size() > 1);

            final boolean anyHidden = hasAnyHiddenChats(activeAccounts);
            if (anyHidden) {
                UiSheetComponents.addToggleRow(
                        activity, p, null, rtl, optionsCard,
                        Translator.get(Keys.FullExportIncludeHidden),
                        Translator.get(Keys.FullExportIncludeHiddenDesc),
                        () -> includeHidden[0],
                        v -> includeHidden[0] = v,
                        null,
                        true);
            }
            sheet.content.addView(optionsCard, UiSheetComponents.matchWrap());

            final TextView statusTv = new TextView(activity);
            statusTv.setTextColor(p.textSecondary);
            statusTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            statusTv.setGravity(Gravity.CENTER);
            statusTv.setVisibility(View.GONE);
            sheet.content.addView(statusTv, UiSheetComponents.topMarginLp(activity, 10));

            final TextView startBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.FullExportAction),
                    UiSheetComponents.BUTTON_PRIMARY);
            final TextView cancelBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.Cancel),
                    UiSheetComponents.BUTTON_DANGER);
            cancelBtn.setVisibility(View.GONE);

            final AtomicBoolean running = new AtomicBoolean(false);
            final AtomicBoolean cancelled = new AtomicBoolean(false);

            final Runnable startWorker = () -> {
                if (!running.compareAndSet(false, true)) return;
                cancelled.set(false);
                startBtn.setVisibility(View.GONE);
                cancelBtn.setVisibility(View.VISIBLE);
                statusTv.setVisibility(View.VISIBLE);
                statusTv.setText(Translator.get(Keys.ExportChatHistoryWorking));

                final List<AccountMeta> chosenAccounts = new ArrayList<>();
                if (scopeIdx[0] == 1) {
                    for (AccountMeta a : activeAccounts) {
                        if (a.accountIndex == currentAcc) {
                            chosenAccounts.add(a);
                            break;
                        }
                    }
                    if (chosenAccounts.isEmpty()) chosenAccounts.add(activeAccounts.get(0));
                } else {
                    chosenAccounts.addAll(activeAccounts);
                }
                final int maxPerChat = ChatHistoryExporter.EXPORT_LIMIT_PRESETS[limitIdx[0]];
                final boolean allowConcealed = includeHidden[0];
                final Context appCtx = activity.getApplicationContext();

                Thread worker = new Thread(() -> runFullExportWorker(
                        activity, appCtx, sheet, statusTv, startBtn, cancelBtn,
                        running, cancelled, chosenAccounts, maxPerChat, allowConcealed),
                        "TeleVipNext-FullExport");
                worker.setDaemon(true);
                worker.start();
            };

            startBtn.setOnClickListener(v -> {
                if (running.get()) return;
                if (includeHidden[0] && anyHidden) {
                    HiddenChatsAuth.promptUnlock(activity, false, decoy -> {
                        if (!decoy) startWorker.run();
                    });
                } else {
                    startWorker.run();
                }
            });

            cancelBtn.setOnClickListener(v -> {
                cancelled.set(true);
                cancelBtn.setEnabled(false);
            });

            sheet.content.addView(startBtn, UiSheetComponents.topMarginLp(activity, 12));
            sheet.content.addView(cancelBtn, UiSheetComponents.topMarginLp(activity, 12));
            if (sheet.dialog != null) {
                sheet.dialog.setOnDismissListener(d -> {
                    if (running.get()) {
                        cancelled.set(true);
                    }
                });
            }
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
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
            int maxPerChat,
            boolean allowConcealed) {
        File tmpZip = null;
        StreamingZipSession zip = null;
        try {
            final long nowMs = System.currentTimeMillis();
            final TimeZone tz = MessageTimeConfig.resolveTimeZone();
            int totalChats = 0;

            for (int ai = 0; ai < accounts.size() && !cancelled.get(); ai++) {
                AccountMeta meta = accounts.get(ai);
                List<Long> dialogIds = queryLocalDialogIds(meta.accountIndex);
                StreamingZipSession.AccountSession accSession = null;

                for (int ci = 0; ci < dialogIds.size() && !cancelled.get(); ci++) {
                    long did = dialogIds.get(ci);
                    if (shouldSkipDialogInExport(meta.accountIndex, did, allowConcealed)) {
                        continue;
                    }
                    final int accPos = ai + 1;
                    final int accTotal = accounts.size();
                    final int chatPos = ci + 1;
                    final int chatTotal = dialogIds.size();
                    MainThread.post(() -> {
                        if (!activity.isFinishing()) {
                            statusTv.setText(Translator.get(
                                    Keys.FullExportProgress, accPos, accTotal, chatPos, chatTotal));
                        }
                    });

                    List<ChatHistoryExporter.ExportedMessage> msgs =
                            ChatHistoryExporter.readLocalDialogMessages(meta.accountIndex, did, 0L, maxPerChat);
                    if (!msgs.isEmpty() && !cancelled.get()) {
                        if (zip == null) {
                            File baseDir = appCtx.getCacheDir();
                            if (baseDir == null) baseDir = appCtx.getFilesDir();
                            tmpZip = File.createTempFile("televip_full_export_", ".zip", baseDir);
                            zip = new StreamingZipSession(
                                    new BufferedOutputStream(new FileOutputStream(tmpZip)), nowMs, tz);
                        }
                        if (accSession == null) {
                            accSession = zip.beginAccount(meta);
                        }
                        String title = ChatHistoryExporter.resolveDialogTitle(meta.accountIndex, did);
                        zip.writeChat(accSession, new ChatExportData(did, title, msgs));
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
