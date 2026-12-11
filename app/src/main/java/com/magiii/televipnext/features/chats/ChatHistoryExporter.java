package com.magiii.televipnext.features.chats;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Toast;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.messages.MessageTimeConfig;
import com.magiii.televipnext.features.messages.ShowDeletedMessages;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.messages.MessageStorage;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.virtuals.ui.ChatActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exports cached chat history directly from Telegram's local {@code MessagesStorage} SQLite
 * database into a self-contained responsive HTML viewer + structured JSON bundle inside a
 * {@code .zip} archive saved to {@code Downloads/} (FR-107).
 */
public final class ChatHistoryExporter {

    public static final int ID_CHAT_MENU_EXPORT_CHAT = -113;
    public static final String FORMAT_ID = "televipnext_chat_export";
    public static final int MAX_LOCAL_EXPORT_MESSAGES = 50_000;

    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static volatile boolean loaded = false;
    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());

    public static final class ExportedMessage {
        public final int id;
        public final long senderId;
        public final String senderName;
        public final int dateSec;
        public final String text;
        public final String mediaLabel;
        public final boolean outgoing;
        public final boolean deleted;

        public ExportedMessage(
                int id,
                long senderId,
                String senderName,
                int dateSec,
                String text,
                String mediaLabel,
                boolean outgoing,
                boolean deleted) {
            this.id = id;
            this.senderId = senderId;
            this.senderName = senderName != null ? senderName : "";
            this.dateSec = dateSec;
            this.text = text != null ? text : "";
            this.mediaLabel = mediaLabel != null ? mediaLabel : "";
            this.outgoing = outgoing;
            this.deleted = deleted;
        }
    }

    private ChatHistoryExporter() {}

    public static void init() {
        if (loaded) return;
        loaded = true;
        try {
            Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
            if (chatCls == null) {
                loaded = false;
                return;
            }
            String createViewName = Obfuscate.getMethodName("ChatActivity", "createView");
            Method createViewMethod = ReflectHelper.findMethodInHierarchy(chatCls, createViewName, Context.class);
            if (createViewMethod == null) {
                loaded = false;
                return;
            }

            HMethod.hookMethod(createViewMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    try {
                        ChatActivity chatActivity = new ChatActivity(param.thisObject);
                        ActionBarMenuItem headerItem = chatActivity.getHeaderItem();
                        if (headerItem != null && headerItem.getActionBarMenuItem() != null) {
                            int iconRes = SettingsIconResolver.resolveDrawableId("msg_download", "msg_share", "msg_save");
                            headerItem.lazilyAddSubItem(
                                    ID_CHAT_MENU_EXPORT_CHAT, iconRes, Translator.get(Keys.ExportChatHistory));
                        }
                        Object actionBar = chatActivity.getActionBar();
                        if (actionBar == null) return;
                        String cbField = Obfuscate.getFieldName("ActionBar", "actionBarMenuOnItemClick");
                        if (ReflectHelper.findFieldIfExists(actionBar.getClass(), cbField) == null) return;
                        Object listener = ReflectHelper.getObjectField(actionBar, cbField);
                        if (listener != null) {
                            hookOnItemClick(listener.getClass());
                        }
                    } catch (Throwable t) {
                        Logger.e(t);
                    }
                }
            });
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    private static void hookOnItemClick(Class<?> listenerCls) {
        if (listenerCls == null || !HOOKED_CLICK_CLASSES.add(listenerCls)) return;
        try {
            String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
            Method m = ReflectHelper.findMethodExactIfExists(listenerCls, onItemClickName, int.class);
            if (m == null) {
                HOOKED_CLICK_CLASSES.remove(listenerCls);
                return;
            }
            HMethod.hookMethod(m, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length == 0 || !(param.args[0] instanceof Integer)) {
                        return;
                    }
                    if ((Integer) param.args[0] != ID_CHAT_MENU_EXPORT_CHAT) return;
                    Object outerChat = resolveOuterChatActivity(param.thisObject);
                    if (outerChat == null) return;
                    param.setResult(null);
                    startExportForChat(outerChat);
                }
            });
        } catch (Throwable t) {
            HOOKED_CLICK_CLASSES.remove(listenerCls);
            Logger.e(t);
        }
    }

    private static Object resolveOuterChatActivity(Object listener) {
        if (listener == null) return null;
        Class<?> chatCls = ClassLoad.getClass(ClassNames.CHAT_ACTIVITY, Utils.classLoader, false);
        if (chatCls == null) return null;
        for (Field f : listener.getClass().getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers()) && chatCls.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    Object v = f.get(listener);
                    if (v != null) return v;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static void startExportForChat(Object chatActivityObj) {
        final Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        ChatActivity ca = new ChatActivity(chatActivityObj);
        final long dialogId = ca.getDialogId();
        if (dialogId == 0L) return;

        final int account = UserConfig.getSelectedAccount();
        final String chatTitle = resolveDialogTitle(account, dialogId);

        Toast.makeText(activity, Translator.get(Keys.ExportChatHistoryWorking), Toast.LENGTH_SHORT).show();

        MessageStorage.getStorage().post(() -> {
            try {
                List<ExportedMessage> messages = readLocalDialogMessages(account, dialogId);
                if (messages.isEmpty()) {
                    AndroidUtilities.runOnUIThread(() ->
                            Toast.makeText(activity, Translator.get(Keys.ExportChatHistoryEmpty), Toast.LENGTH_SHORT).show());
                    return;
                }
                String fileName = buildArchiveFileName(chatTitle, dialogId, System.currentTimeMillis());
                String savedTarget = writeZipToDownloads(activity, fileName, chatTitle, dialogId, messages);
                AndroidUtilities.runOnUIThread(() -> {
                    if (savedTarget != null) {
                        String msg = String.format(Locale.getDefault(),
                                Translator.get(Keys.ExportChatHistorySuccess), messages.size(), savedTarget);
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(activity, Translator.get(Keys.ExportChatHistoryFailed), Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Throwable t) {
                Logger.e(t);
                AndroidUtilities.runOnUIThread(() ->
                        Toast.makeText(activity, Translator.get(Keys.ExportChatHistoryFailed), Toast.LENGTH_SHORT).show());
            }
        });
    }

    private static List<ExportedMessage> readLocalDialogMessages(int account, long dialogId) {
        List<ExportedMessage> out = new ArrayList<>();
        MessagesStorage ms = MessagesStorage.getInstance(account);
        MessagesController mc = MessagesController.getInstance(account);
        if (ms == null) return out;
        SQLiteDatabase db = ms.getDatabase();
        if (db == null) return out;

        SQLiteCursor cursor = null;
        try {
            String query = "SELECT data, mid, date, out FROM messages_v2 WHERE uid = " + dialogId
                    + " ORDER BY date ASC, mid ASC LIMIT " + MAX_LOCAL_EXPORT_MESSAGES;
            cursor = db.queryFinalized(query, new Object[]{});
            if (cursor == null) return out;
            while (cursor.next()) {
                NativeByteBuffer data = null;
                try {
                    data = cursor.byteBufferValue(0);
                    int mid = cursor.intValue(1);
                    int date = cursor.intValue(2);
                    boolean isOut = cursor.intValue(3) != 0;
                    if (data == null || data.nativeByteBuffer == null) continue;
                    int ctor = data.readInt32(false);
                    TLRPC.Message msg = TLRPC.Message.TLdeserialize(data, ctor, false);
                    if (msg == null || msg.get_Message() == null) continue;

                    Object raw = msg.get_Message();
                    String text = MappedReflect.getString(raw, "TLRPC$Message", "message");
                    long senderId = extractSenderId(raw);
                    String senderName = resolveSenderName(mc, senderId, isOut);
                    boolean deleted = (msg.getFlags() & ShowDeletedMessages.FLAG_DELETED) != 0;
                    String mediaLabel = extractMediaLabel(raw);
                    if ((text == null || text.isEmpty()) && mediaLabel.isEmpty()) {
                        continue;
                    }
                    out.add(new ExportedMessage(mid, senderId, senderName, date, text, mediaLabel, isOut, deleted));
                } catch (Throwable ignored) {
                } finally {
                    if (data != null) {
                        try { data.reuse(); } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        } finally {
            if (cursor != null) {
                try { cursor.dispose(); } catch (Throwable ignored) {}
            }
        }
        return out;
    }

    private static long extractSenderId(Object rawMsg) {
        try {
            Object fromId = MappedReflect.getObject(rawMsg, "TLRPC$Message", "from_id");
            if (fromId != null) {
                long uid = MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id");
                if (uid != 0L) return uid;
                long cid = MappedReflect.getLong(fromId, "TLRPC$Peer", "channel_id");
                if (cid != 0L) return -cid;
                long gid = MappedReflect.getLong(fromId, "TLRPC$Peer", "chat_id");
                if (gid != 0L) return -gid;
            }
        } catch (Throwable ignored) {}
        return 0L;
    }

    private static String extractMediaLabel(Object rawMsg) {
        try {
            Object media = MappedReflect.getObject(rawMsg, "TLRPC$Message", "media");
            if (media == null) return "";
            if (ClassLoad.isTlInstance(media, ClassNames.TLRPC_MESSAGE_MEDIA_EMPTY, "TL_messageMediaEmpty")) {
                return "";
            }
            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (photo != null) return "[Photo]";
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null) {
                String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
                if (mime != null && mime.startsWith("video/")) return "[Video]";
                if (mime != null && mime.startsWith("audio/")) return "[Audio]";
                return "[File]";
            }
            return "[Media]";
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String resolveSenderName(MessagesController mc, long senderId, boolean isOut) {
        if (isOut) return "You";
        if (mc == null || senderId == 0L) return "";
        try {
            if (senderId > 0L) {
                Object user = mc.getUser(senderId);
                if (user != null) {
                    String fn = MappedReflect.getString(user, "TLRPC$User", "first_name");
                    String ln = MappedReflect.getString(user, "TLRPC$User", "last_name");
                    String full = ((fn != null ? fn : "") + " " + (ln != null ? ln : "")).trim();
                    if (!full.isEmpty()) return full;
                }
            } else {
                Object chat = mc.getChat(-senderId);
                if (chat != null) {
                    String title = MappedReflect.getString(chat, "TLRPC$Chat", "title");
                    if (title != null && !title.isEmpty()) return title;
                }
            }
        } catch (Throwable ignored) {}
        return String.valueOf(senderId);
    }

    private static String resolveDialogTitle(int account, long dialogId) {
        try {
            MessagesController mc = MessagesController.getInstance(account);
            if (mc != null) {
                if (dialogId > 0L) {
                    Object u = mc.getUser(dialogId);
                    if (u != null) {
                        String fn = MappedReflect.getString(u, "TLRPC$User", "first_name");
                        String ln = MappedReflect.getString(u, "TLRPC$User", "last_name");
                        String full = ((fn != null ? fn : "") + " " + (ln != null ? ln : "")).trim();
                        if (!full.isEmpty()) return full;
                    }
                } else {
                    Object c = mc.getChat(-dialogId);
                    if (c != null) {
                        String title = MappedReflect.getString(c, "TLRPC$Chat", "title");
                        if (title != null && !title.isEmpty()) return title;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return "Chat_" + dialogId;
    }

    // =========================================================================
    // PURE-JAVA JSON, HTML & ZIP ARCHIVE BUILDERS (100% UNIT-TESTED)
    // =========================================================================

    public static String buildArchiveFileName(String chatTitle, long dialogId, long nowMs) {
        String safeTitle = sanitizeFileSegment(chatTitle);
        if (safeTitle.isEmpty()) safeTitle = "chat_" + Math.abs(dialogId);
        SimpleDateFormat sdf = new SimpleDateFormat("yyyyMMdd_HHmm", Locale.US);
        sdf.setTimeZone(MessageTimeConfig.resolveTimeZone());
        return "TeleVipNext_" + safeTitle + "_" + sdf.format(new Date(nowMs)) + ".zip";
    }

    public static String sanitizeFileSegment(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length() && sb.length() < 32; i++) {
            char c = raw.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '-') {
                sb.append(c);
            } else if (c == ' ') {
                sb.append('_');
            }
        }
        return sb.toString().replaceAll("_+", "_").replaceAll("^_|_$", "");
    }

    public static String buildJson(String chatTitle, long dialogId, List<ExportedMessage> messages, long exportedAtMs) {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT_ID);
        root.addProperty("version", 1);
        root.addProperty("dialog_id", dialogId);
        root.addProperty("title", chatTitle != null ? chatTitle : "");
        root.addProperty("exported_at_ms", exportedAtMs);
        JsonArray arr = new JsonArray();
        if (messages != null) {
            for (ExportedMessage m : messages) {
                if (m == null) continue;
                JsonObject o = new JsonObject();
                o.addProperty("id", m.id);
                o.addProperty("sender_id", m.senderId);
                o.addProperty("sender", m.senderName);
                o.addProperty("date", m.dateSec);
                o.addProperty("outgoing", m.outgoing);
                if (m.deleted) o.addProperty("deleted", true);
                if (!m.mediaLabel.isEmpty()) o.addProperty("media", m.mediaLabel);
                o.addProperty("text", m.text);
                arr.add(o);
            }
        }
        root.addProperty("message_count", arr.size());
        root.add("messages", arr);
        return PRETTY_GSON.toJson(root);
    }

    public static String buildHtml(String chatTitle, long dialogId, List<ExportedMessage> messages, TimeZone timeZone) {
        TimeZone tz = timeZone != null ? timeZone : TimeZone.getDefault();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        fmt.setTimeZone(tz);

        String safeTitle = escapeHtml(chatTitle != null && !chatTitle.isEmpty() ? chatTitle : ("Chat " + dialogId));
        int count = messages != null ? messages.size() : 0;

        StringBuilder sb = new StringBuilder(Math.max(2048, count * 220));
        sb.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
                .append("<title>").append(safeTitle).append(" - TeleVip Next Export</title>")
                .append("<style>")
                .append(":root{color-scheme:light dark;--bg:#f2f4f8;--card:#fff;--out:#dcf4ff;--in:#fff;--fg:#111827;--muted:#6b7280;--accent:#2a85ff;--del:#dc2626}")
                .append("@media(prefers-color-scheme:dark){:root{--bg:#0e131b;--card:#171f2b;--out:#1d3a5c;--in:#1b2432;--fg:#f3f4f6;--muted:#9ca3af;--accent:#5ab0ff;--del:#f87171}}")
                .append("body{margin:0;font-family:-apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif;background:var(--bg);color:var(--fg)}")
                .append("header{position:sticky;top:0;background:var(--card);padding:14px 18px;border-bottom:1px solid rgba(128,128,128,.2);display:flex;gap:12px;align-items:center;justify-content:space-between;flex-wrap:wrap}")
                .append("header h1{margin:0;font-size:17px}header small{color:var(--muted)}")
                .append("#q{padding:7px 12px;border-radius:10px;border:1px solid rgba(128,128,128,.3);background:var(--bg);color:var(--fg);min-width:200px}")
                .append("main{max-width:840px;margin:16px auto;padding:0 12px 48px;display:flex;flex-direction:column;gap:8px}")
                .append(".m{max-width:82%;padding:10px 13px;border-radius:14px;background:var(--in);box-shadow:0 1px 2px rgba(0,0,0,.06);word-break:break-word}")
                .append(".m.o{align-self:flex-end;background:var(--out)}.m.d{border:1px dashed var(--del)}")
                .append(".h{font-size:12px;font-weight:600;color:var(--accent);margin-bottom:4px;display:flex;justify-content:space-between;gap:12px}")
                .append(".t{white-space:pre-wrap;line-height:1.45}.meta{font-size:11px;color:var(--muted);margin-top:4px;text-align:right}")
                .append(".med{display:inline-block;font-size:11px;padding:2px 7px;border-radius:6px;background:rgba(42,133,255,.15);color:var(--accent);margin-bottom:4px}")
                .append("</style></head><body>")
                .append("<header><div><h1>").append(safeTitle).append("</h1><small>ID ")
                .append(dialogId).append(" · ").append(count).append(" messages</small></div>")
                .append("<input id=\"q\" type=\"search\" placeholder=\"Filter messages...\"></header><main id=\"list\">");

        if (messages != null) {
            for (ExportedMessage m : messages) {
                if (m == null) continue;
                sb.append("<article class=\"m");
                if (m.outgoing) sb.append(" o");
                if (m.deleted) sb.append(" d");
                sb.append("\">");
                if (!m.senderName.isEmpty()) {
                    sb.append("<div class=\"h\"><span>").append(escapeHtml(m.senderName)).append("</span>");
                    if (m.deleted) sb.append("<span style=\"color:var(--del)\">Deleted</span>");
                    sb.append("</div>");
                }
                if (!m.mediaLabel.isEmpty()) {
                    sb.append("<div class=\"med\">").append(escapeHtml(m.mediaLabel)).append("</div>");
                }
                if (!m.text.isEmpty()) {
                    sb.append("<div class=\"t\">").append(escapeHtml(m.text)).append("</div>");
                }
                String ts = m.dateSec > 0 ? fmt.format(new Date(m.dateSec * 1000L)) : "";
                sb.append("<div class=\"meta\">#").append(m.id);
                if (!ts.isEmpty()) sb.append(" · ").append(escapeHtml(ts));
                sb.append("</div></article>");
            }
        }

        sb.append("</main><script>")
                .append("document.getElementById('q').addEventListener('input',function(e){")
                .append("var s=e.target.value.toLowerCase();")
                .append("document.querySelectorAll('.m').forEach(function(el){")
                .append("el.style.display=!s||el.textContent.toLowerCase().indexOf(s)!==-1?'':'none';")
                .append("});});</script></body></html>");
        return sb.toString();
    }

    public static void writeZipArchive(
            OutputStream out,
            String chatTitle,
            long dialogId,
            List<ExportedMessage> messages,
            long exportedAtMs,
            TimeZone timeZone) throws IOException {
        byte[] jsonBytes = buildJson(chatTitle, dialogId, messages, exportedAtMs).getBytes(StandardCharsets.UTF_8);
        byte[] htmlBytes = buildHtml(chatTitle, dialogId, messages, timeZone).getBytes(StandardCharsets.UTF_8);
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            zos.putNextEntry(new ZipEntry("index.html"));
            zos.write(htmlBytes);
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("messages.json"));
            zos.write(jsonBytes);
            zos.closeEntry();
            zos.finish();
        }
    }

    public static String escapeHtml(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length() + 16);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&#39;"); break;
                default: sb.append(c); break;
            }
        }
        return sb.toString();
    }

    private static String writeZipToDownloads(
            Context ctx,
            String fileName,
            String chatTitle,
            long dialogId,
            List<ExportedMessage> messages) {
        long nowMs = System.currentTimeMillis();
        TimeZone tz = MessageTimeConfig.resolveTimeZone();
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            cv.put(MediaStore.Downloads.IS_PENDING, 1);
            ContentResolver cr = ctx.getContentResolver();
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri != null) {
                boolean ok = false;
                try (OutputStream os = cr.openOutputStream(uri)) {
                    if (os != null) {
                        writeZipArchive(os, chatTitle, dialogId, messages, nowMs, tz);
                        ok = true;
                        ContentValues done = new ContentValues();
                        done.put(MediaStore.Downloads.IS_PENDING, 0);
                        try { cr.update(uri, done, null, null); } catch (Throwable ignored) {}
                        return "Downloads/" + fileName;
                    }
                } finally {
                    if (!ok) {
                        try { cr.delete(uri, null, null); } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable ignored) {}

        try {
            File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) dir = ctx.getExternalFilesDir(null);
            if (dir == null) return null;
            if (!dir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
            }
            File f = new File(dir, fileName);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                writeZipArchive(fos, chatTitle, dialogId, messages, nowMs, tz);
            }
            return "Downloads/" + f.getName();
        } catch (Throwable t) {
            Logger.e(t);
            return null;
        }
    }
}
