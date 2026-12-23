package com.magiii.televipnext.features.chats.export;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.gson.stream.JsonWriter;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.messages.time.MessageTimeConfig;
import com.magiii.televipnext.features.messages.deleted.ShowDeletedMessages;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiTimeRangeSelection;
import com.magiii.televipnext.core.utils.DownloadsFileWriter;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;
import com.magiii.televipnext.telegram.virtuals.messenger.DispatchQueue;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesStorage;
import com.magiii.televipnext.telegram.virtuals.messenger.UserConfig;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteCursor;
import com.magiii.televipnext.telegram.virtuals.sqlite.SQLiteDatabase;
import com.magiii.televipnext.telegram.virtuals.tgnet.NativeByteBuffer;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;
import com.magiii.televipnext.telegram.virtuals.ui.ChatActivity;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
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
 * Exports cached chat history directly from Telegram's local {@code MessagesStorage} SQLite
 * database into a self-contained responsive HTML viewer + structured JSON bundle inside a
 * {@code .zip} archive saved to {@code Downloads/} (FR-107).
 */
public final class ChatHistoryExporter {

    public static final String FORMAT_ID = "televipnext_chat_export";
    private static final long CHUNK_QUERY_TIMEOUT_SEC = 15L;
    private static final int SQLITE_CHUNK_SIZE = 500;
    private static final int STREAM_BUF_CHARS = 16 * 1024;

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

    public static void startExportForChat(Object chatActivityObj) {
        final Activity activity = Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;

        ChatActivity ca = new ChatActivity(chatActivityObj);
        final long dialogId = ca.getDialogId();
        if (dialogId == 0L) return;

        int resolvedAccount = MessagesStorage.resolveAccountFromController(chatActivityObj);
        final int account = resolvedAccount >= 0 ? resolvedAccount : UserConfig.getSelectedAccount();
        if (com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(account, dialogId)) {
            com.magiii.televipnext.features.hiddenchats.HiddenChatsAuth.promptUnlock(activity, false, decoy -> {
                if (!decoy) {
                    startExportForChat(chatActivityObj);
                }
            });
            return;
        }
        final long topicId = ca.getTopicId();
        final String chatTitle = resolveDialogTitle(account, dialogId);
        showExportPickerSheet(activity, account, dialogId, topicId, chatTitle);
    }

    private static void showExportPickerSheet(
            Activity activity,
            int account,
            long dialogId,
            long topicId,
            String chatTitle) {
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            String subtitle = topicId > 0L ? (chatTitle + " \u00B7 #" + topicId) : chatTitle;
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.ExportChatHistory), subtitle, 0.84f, 660);
            sheet.enableKeyboardInsets();

            LinearLayout optionsCard = UiSheetComponents.createCard(activity, p);
            final int[] limitHolder = {ChatExportOptions.DEFAULT_PER_CHAT_LIMIT};
            final UiTimeRangeSelection[] windowHolder = {UiTimeRangeSelection.all()};
            final ChatExportOptions.ExportFormat[] formatHolder = {ChatExportOptions.ExportFormat.HTML_AND_JSON};
            final boolean[] topicOnly = {topicId > 0L};

            ChatExportSheetUi.addLimitSection(
                    activity, p, mediumTf, rtl, optionsCard,
                    Translator.get(Keys.ExportChatHistoryLimitLabel),
                    Translator.get(Keys.FullExportLimitDesc),
                    limitHolder,
                    null,
                    false);
            ChatExportSheetUi.addTimeWindowSection(
                    activity, p, mediumTf, rtl, optionsCard,
                    windowHolder,
                    null,
                    true);
            ChatExportSheetUi.addFormatSection(
                    activity, p, mediumTf, rtl, optionsCard,
                    formatHolder,
                    null,
                    true);
            if (topicId > 0L) {
                UiSheetComponents.addToggleRow(
                        activity, p, null, rtl, optionsCard,
                        Translator.get(Keys.ExportChatHistoryTopicOnly),
                        null,
                        () -> topicOnly[0],
                        v -> topicOnly[0] = v,
                        null,
                        true);
            }
            sheet.content.addView(optionsCard, UiSheetComponents.matchWrap());

            TextView startBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.ExportChatHistoryStart),
                    UiSheetComponents.BUTTON_PRIMARY);
            startBtn.setOnClickListener(v -> {
                sheet.dismiss();
                long chosenTopicId = (topicId > 0L && topicOnly[0]) ? topicId : 0L;
                ChatExportOptions opts = ChatExportOptions.builder()
                        .maxMessagesPerChat(limitHolder[0])
                        .timeWindow(windowHolder[0])
                        .format(formatHolder[0])
                        .build();
                runExportAsync(activity, account, dialogId, chosenTopicId, chatTitle, opts);
            });
            sheet.content.addView(startBtn, UiSheetComponents.topMarginLp(activity, 12));
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
            runExportAsync(activity, account, dialogId, topicId, chatTitle, ChatExportOptions.defaults());
        }
    }

    private static void runExportAsync(
            Activity activity,
            int account,
            long dialogId,
            long topicId,
            String chatTitle,
            ChatExportOptions options) {
        final Context appCtx = activity.getApplicationContext();
        final WeakReference<Activity> activityRef = new WeakReference<>(activity);
        final ChatExportOptions cfg = options != null ? options : ChatExportOptions.defaults();
        final String effectiveTitle = topicId > 0L ? (chatTitle + " (Topic #" + topicId + ")") : chatTitle;

        Toast.makeText(activity, Translator.get(Keys.ExportChatHistoryWorking), Toast.LENGTH_SHORT).show();

        com.magiii.televipnext.core.utils.ModuleStorage.heavyIo().execute(() -> {
            try {
                long nowMs = System.currentTimeMillis();
                List<ExportedMessage> messages = readLocalDialogMessages(
                        account, dialogId, topicId, cfg, nowMs / 1000L, null);
                if (messages.isEmpty()) {
                    showExportToast(activityRef, appCtx, Translator.get(Keys.ExportChatHistoryEmpty), Toast.LENGTH_SHORT);
                    return;
                }
                String fileName = buildArchiveFileName(effectiveTitle, dialogId, nowMs);
                String savedTarget = writeZipToDownloads(
                        appCtx, fileName, effectiveTitle, dialogId, messages, cfg.format);
                if (savedTarget != null) {
                    String msg = Translator.get(Keys.ExportChatHistorySuccess, messages.size(), savedTarget);
                    showExportToast(activityRef, appCtx, msg, Toast.LENGTH_LONG);
                } else {
                    showExportToast(activityRef, appCtx, Translator.get(Keys.ExportChatHistoryFailed), Toast.LENGTH_SHORT);
                }
            } catch (Throwable t) {
                Logger.e(t);
                showExportToast(activityRef, appCtx, Translator.get(Keys.ExportChatHistoryFailed), Toast.LENGTH_SHORT);
            }
        });
    }

    private static void showExportToast(
            WeakReference<Activity> activityRef, Context appCtx, String message, int duration) {
        MainThread.post(() -> {
            Activity act = activityRef.get();
            Context toastCtx = (act != null && !act.isFinishing()) ? act : appCtx;
            if (toastCtx != null) {
                Toast.makeText(toastCtx, message, duration).show();
            }
        });
    }

    public static int normalizeExportLimit(int requested) {
        return ChatExportOptions.UNLIMITED >= requested ? ChatExportOptions.UNLIMITED : requested;
    }

    public static String buildSelectMessagesSql(String table, long dialogId, int limit) {
        String base = "SELECT data, mid, date, out FROM " + table + " WHERE uid = " + dialogId
                + " ORDER BY date DESC, mid DESC";
        int normalized = normalizeExportLimit(limit);
        return normalized > 0 ? (base + " LIMIT " + normalized) : base;
    }

    static String buildSelectMessagesChunkSql(
            String table, long dialogId, int beforeDate, int beforeMid, int chunkSize, boolean hasCursor) {
        return buildSelectMessagesChunkSql(table, dialogId, beforeDate, beforeMid, 0, chunkSize, hasCursor);
    }

    static String buildSelectMessagesChunkSql(
            String table,
            long dialogId,
            int beforeDate,
            int beforeMid,
            int minDateSec,
            int chunkSize,
            boolean hasCursor) {
        return buildSelectMessagesChunkSql(
                table, dialogId, beforeDate, beforeMid, minDateSec, 0, chunkSize, hasCursor);
    }

    static String buildSelectMessagesChunkSql(
            String table,
            long dialogId,
            int beforeDate,
            int beforeMid,
            int minDateSec,
            int maxDateSec,
            int chunkSize,
            boolean hasCursor) {
        int safeChunk = chunkSize > 0 ? chunkSize : SQLITE_CHUNK_SIZE;
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT data, mid, date, out FROM ").append(table)
                .append(" WHERE uid = ").append(dialogId);
        if (minDateSec > 0) {
            sql.append(" AND date >= ").append(minDateSec);
        }
        if (maxDateSec > 0) {
            sql.append(" AND date <= ").append(maxDateSec);
        }
        if (hasCursor) {
            sql.append(" AND (date < ").append(beforeDate)
                    .append(" OR (date = ").append(beforeDate)
                    .append(" AND mid < ").append(beforeMid).append("))");
        }
        sql.append(" ORDER BY date DESC, mid DESC LIMIT ").append(safeChunk);
        return sql.toString();
    }

    public static boolean matchesTopicId(
            int msgId, int replyToTopId, int replyToMsgId, boolean forumTopic, long topicId) {
        if (topicId <= 0L || msgId == topicId) return true;
        if (replyToTopId > 0) return replyToTopId == topicId;
        return forumTopic && replyToMsgId == topicId;
    }

    public static List<ExportedMessage> readLocalDialogMessages(
            int account, long dialogId, long topicId, int maxMessages) {
        ChatExportOptions opts = ChatExportOptions.builder()
                .maxMessagesPerChat(maxMessages > 0 ? maxMessages : ChatExportOptions.UNLIMITED)
                .build();
        return readLocalDialogMessages(account, dialogId, topicId, opts, System.currentTimeMillis() / 1000L, null);
    }

    public static List<ExportedMessage> readLocalDialogMessages(
            int account,
            long dialogId,
            long topicId,
            ChatExportOptions options,
            long nowSec,
            AtomicBoolean cancelled) {
        final MessagesStorage ms = MessagesStorage.getInstance(account);
        final MessagesController mc = MessagesController.getInstance(account);
        if (ms == null) return Collections.emptyList();
        final DispatchQueue storageQueue = ms.getStorageQueue();
        if (storageQueue == null) {
            Logger.w("ChatHistoryExporter: storageQueue unavailable for account " + account);
            return Collections.emptyList();
        }

        final ChatExportOptions cfg = options != null ? options : ChatExportOptions.defaults();
        final int targetLimit = cfg.isUnlimited() ? Integer.MAX_VALUE : cfg.maxMessagesPerChat;
        final int minDateSec = cfg.resolveMinDateSec(nowSec);
        final int maxDateSec = cfg.resolveMaxDateSec();
        final Set<Integer> seenMids = new HashSet<>();
        final java.util.Map<Long, String> senderNameCache = new java.util.HashMap<>();
        final List<ExportedMessage> out = new ArrayList<>();
        String[] tables = topicId > 0L
                ? new String[]{"messages_topics", "messages_v2"}
                : new String[]{"messages_v2", "messages_topics"};

        for (String table : tables) {
            if (cancelled != null && cancelled.get()) break;
            boolean hasCursor = false;
            int cursorDate = 0;
            int cursorMid = 0;
            int tableCollected = 0;
            final boolean checkCrossTableSeen = !seenMids.isEmpty();

            while (tableCollected < targetLimit && (cancelled == null || !cancelled.get())) {
                final int remainingNeeded = targetLimit == Integer.MAX_VALUE
                        ? SQLITE_CHUNK_SIZE
                        : Math.min(SQLITE_CHUNK_SIZE, Math.max(SQLITE_CHUNK_SIZE, (targetLimit - tableCollected) * 2));
                final int chunkCap = Math.min(SQLITE_CHUNK_SIZE, remainingNeeded);
                final String query = buildSelectMessagesChunkSql(
                        table, dialogId, cursorDate, cursorMid, minDateSec, maxDateSec, chunkCap, hasCursor);
                final int[] chunkStats = new int[4]; // [rowsRead, lastDate, lastMid, addedCount]
                final CountDownLatch latch = new CountDownLatch(1);
                final int limitRemaining = targetLimit == Integer.MAX_VALUE
                        ? Integer.MAX_VALUE
                        : (targetLimit - tableCollected);

                final List<ExportedMessage> chunkItems = new ArrayList<>();

                // Keyset pagination executes per-chunk on storageQueue so large or unlimited archives stay non-blocking
                storageQueue.postRunnable(() -> {
                    SQLiteCursor cursor = null;
                    Set<Integer> chunkMids = new HashSet<>();
                    try {
                        SQLiteDatabase db = ms.getDatabase();
                        if (db == null) return;
                        cursor = db.queryFinalized(query, new Object[]{});
                        if (cursor == null) return;
                        while (cursor.next()) {
                            if (cancelled != null && cancelled.get()) break;
                            chunkStats[0]++;
                            NativeByteBuffer data = null;
                            try {
                                data = cursor.byteBufferValue(0);
                                int mid = cursor.intValue(1);
                                int date = cursor.intValue(2);
                                boolean isOut = cursor.intValue(3) != 0;
                                chunkStats[1] = date;
                                chunkStats[2] = mid;
                                if ((checkCrossTableSeen && seenMids.contains(mid)) || !chunkMids.add(mid)) {
                                    continue;
                                }
                                if (data == null || data.nativeByteBuffer == null) continue;
                                data.position(0);
                                int ctor = data.readInt32(false);
                                TLRPC.Message msg = TLRPC.Message.TLdeserialize(data, ctor, false);
                                if (msg == null || msg.get_Message() == null) continue;

                                Object raw = msg.get_Message();
                                if (topicId > 0L) {
                                    Object replyTo = MappedReflect.getObject(raw, "TLRPC$Message", "reply_to");
                                    int replyTop = replyTo != null
                                            ? MappedReflect.getInt(replyTo, "TLRPC$MessageReplyHeader", "reply_to_top_id", 0) : 0;
                                    int replyMsg = replyTo != null
                                            ? MappedReflect.getInt(replyTo, "TLRPC$MessageReplyHeader", "reply_to_msg_id", 0) : 0;
                                    boolean forumTopic = replyTo != null
                                            && MappedReflect.getBoolean(replyTo, "TLRPC$MessageReplyHeader", "forum_topic", false);
                                    if (!matchesTopicId(mid, replyTop, replyMsg, forumTopic, topicId)) {
                                        continue;
                                    }
                                }
                                String text = MappedReflect.getString(raw, "TLRPC$Message", "message");
                                long senderId = extractSenderId(raw);
                                String senderName = resolveSenderNameCached(mc, senderId, isOut, senderNameCache);
                                boolean deleted = (msg.getFlags() & ShowDeletedMessages.FLAG_DELETED) != 0;
                                String mediaLabel = extractMediaLabel(raw);
                                if ((text == null || text.isEmpty()) && mediaLabel.isEmpty()) {
                                    continue;
                                }
                                chunkItems.add(new ExportedMessage(
                                        mid, senderId, senderName, date, text, mediaLabel, isOut, deleted));
                                chunkStats[3]++;
                                if (chunkStats[3] >= limitRemaining) {
                                    break;
                                }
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
                        latch.countDown();
                    }
                });

                try {
                    if (!latch.await(CHUNK_QUERY_TIMEOUT_SEC, TimeUnit.SECONDS)) {
                        Logger.w("ChatHistoryExporter: storageQueue chunk timed out after " + CHUNK_QUERY_TIMEOUT_SEC + "s");
                        break;
                    }
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }

                for (ExportedMessage m : chunkItems) {
                    if (seenMids.add(m.id)) {
                        out.add(m);
                        tableCollected++;
                    }
                }
                if (chunkStats[0] < chunkCap) {
                    break;
                }
                hasCursor = true;
                cursorDate = chunkStats[1];
                cursorMid = chunkStats[2];
            }
        }

        // Keep newest messages when bounded, then return chronological order (oldest -> newest)
        if (!cfg.isUnlimited() && out.size() > targetLimit) {
            out.sort((a, b) -> {
                int c = Integer.compare(b.dateSec, a.dateSec);
                return c != 0 ? c : Integer.compare(b.id, a.id);
            });
            List<ExportedMessage> result = new ArrayList<>(out.subList(0, targetLimit));
            result.sort(Comparator.comparingInt((ExportedMessage m) -> m.dateSec).thenComparingInt(m -> m.id));
            return result;
        }
        out.sort(Comparator.comparingInt((ExportedMessage m) -> m.dateSec).thenComparingInt(m -> m.id));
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

    public static String extractMediaLabel(Object rawMsg) {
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

    private static String resolveSenderNameCached(
            MessagesController mc, long senderId, boolean isOut, java.util.Map<Long, String> cache) {
        if (isOut) return "You";
        if (mc == null || senderId == 0L) return "";
        String cached = cache.get(senderId);
        if (cached != null) return cached;
        String resolved = resolveSenderName(mc, senderId, false);
        cache.put(senderId, resolved);
        return resolved;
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

    public static String resolveDialogTitle(int account, long dialogId) {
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
        StringWriter sw = new StringWriter();
        try {
            writeJson(sw, chatTitle, dialogId, messages, exportedAtMs);
        } catch (IOException ignored) {}
        return sw.toString();
    }

    public static void writeJson(
            Writer out,
            String chatTitle,
            long dialogId,
            List<ExportedMessage> messages,
            long exportedAtMs) throws IOException {
        int nonNullCount = 0;
        if (messages != null) {
            for (ExportedMessage m : messages) {
                if (m != null) nonNullCount++;
            }
        }
        JsonWriter jw = new JsonWriter(out);
        jw.setIndent("  ");
        jw.setHtmlSafe(false);
        jw.beginObject();
        jw.name("format").value(FORMAT_ID);
        jw.name("version").value(1);
        jw.name("dialog_id").value(dialogId);
        jw.name("title").value(chatTitle != null ? chatTitle : "");
        jw.name("exported_at_ms").value(exportedAtMs);
        jw.name("message_count").value(nonNullCount);
        jw.name("messages").beginArray();
        if (messages != null) {
            for (ExportedMessage m : messages) {
                if (m == null) continue;
                jw.beginObject();
                jw.name("id").value(m.id);
                jw.name("sender_id").value(m.senderId);
                jw.name("sender").value(m.senderName);
                jw.name("date").value(m.dateSec);
                jw.name("outgoing").value(m.outgoing);
                if (m.deleted) jw.name("deleted").value(true);
                if (!m.mediaLabel.isEmpty()) jw.name("media").value(m.mediaLabel);
                jw.name("text").value(m.text);
                jw.endObject();
            }
        }
        jw.endArray();
        jw.endObject();
        jw.flush();
    }

    public static String buildHtml(String chatTitle, long dialogId, List<ExportedMessage> messages, TimeZone timeZone) {
        int count = messages != null ? messages.size() : 0;
        StringWriter sw = new StringWriter(Math.max(2048, Math.min(count * 220, 2 * 1024 * 1024)));
        try {
            writeHtml(sw, chatTitle, dialogId, messages, timeZone);
        } catch (IOException ignored) {}
        return sw.toString();
    }

    public static void writeHtml(
            Writer out,
            String chatTitle,
            long dialogId,
            List<ExportedMessage> messages,
            TimeZone timeZone) throws IOException {
        TimeZone tz = timeZone != null ? timeZone : TimeZone.getDefault();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        fmt.setTimeZone(tz);

        String safeTitle = escapeHtml(chatTitle != null && !chatTitle.isEmpty() ? chatTitle : ("Chat " + dialogId));
        int count = messages != null ? messages.size() : 0;

        out.write("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">");
        out.write("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">");
        out.write("<title>");
        out.write(safeTitle);
        out.write(" - TeleVip Next Export</title>");
        out.write("<style>");
        out.write(":root{color-scheme:light dark;--bg:#f2f4f8;--card:#fff;--out:#dcf4ff;--in:#fff;--fg:#111827;--muted:#6b7280;--accent:#2a85ff;--del:#dc2626}");
        out.write("@media(prefers-color-scheme:dark){:root{--bg:#0e131b;--card:#171f2b;--out:#1d3a5c;--in:#1b2432;--fg:#f3f4f6;--muted:#9ca3af;--accent:#5ab0ff;--del:#f87171}}");
        out.write("body{margin:0;font-family:-apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif;background:var(--bg);color:var(--fg)}");
        out.write("header{position:sticky;top:0;background:var(--card);padding:14px 18px;border-bottom:1px solid rgba(128,128,128,.2);display:flex;gap:12px;align-items:center;justify-content:space-between;flex-wrap:wrap}");
        out.write("header h1{margin:0;font-size:17px}header small{color:var(--muted)}");
        out.write("#q{padding:7px 12px;border-radius:10px;border:1px solid rgba(128,128,128,.3);background:var(--bg);color:var(--fg);min-width:200px}");
        out.write("main{max-width:840px;margin:16px auto;padding:0 12px 48px;display:flex;flex-direction:column;gap:8px}");
        out.write(".m{max-width:82%;padding:10px 13px;border-radius:14px;background:var(--in);box-shadow:0 1px 2px rgba(0,0,0,.06);word-break:break-word}");
        out.write(".m.o{align-self:flex-end;background:var(--out)}.m.d{border:1px dashed var(--del)}");
        out.write(".h{font-size:12px;font-weight:600;color:var(--accent);margin-bottom:4px;display:flex;justify-content:space-between;gap:12px}");
        out.write(".t{white-space:pre-wrap;line-height:1.45}.meta{font-size:11px;color:var(--muted);margin-top:4px;text-align:right}");
        out.write(".med{display:inline-block;font-size:11px;padding:2px 7px;border-radius:6px;background:rgba(42,133,255,.15);color:var(--accent);margin-bottom:4px}");
        out.write("</style></head><body>");
        out.write("<header><div><h1>");
        out.write(safeTitle);
        out.write("</h1><small>ID ");
        out.write(Long.toString(dialogId));
        out.write(" · ");
        out.write(Integer.toString(count));
        out.write(" messages</small></div>");
        out.write("<input id=\"q\" type=\"search\" placeholder=\"Filter messages...\"></header><main id=\"list\">");

        if (messages != null) {
            for (ExportedMessage m : messages) {
                if (m == null) continue;
                out.write("<article class=\"m");
                if (m.outgoing) out.write(" o");
                if (m.deleted) out.write(" d");
                out.write("\">");
                if (!m.senderName.isEmpty()) {
                    out.write("<div class=\"h\"><span>");
                    out.write(escapeHtml(m.senderName));
                    out.write("</span>");
                    if (m.deleted) out.write("<span style=\"color:var(--del)\">Deleted</span>");
                    out.write("</div>");
                }
                if (!m.mediaLabel.isEmpty()) {
                    out.write("<div class=\"med\">");
                    out.write(escapeHtml(m.mediaLabel));
                    out.write("</div>");
                }
                if (!m.text.isEmpty()) {
                    out.write("<div class=\"t\">");
                    out.write(escapeHtml(m.text));
                    out.write("</div>");
                }
                String ts = m.dateSec > 0 ? fmt.format(new Date(m.dateSec * 1000L)) : "";
                out.write("<div class=\"meta\">#");
                out.write(Integer.toString(m.id));
                if (!ts.isEmpty()) {
                    out.write(" · ");
                    out.write(escapeHtml(ts));
                }
                out.write("</div></article>");
            }
        }

        out.write("</main><script>");
        out.write("document.getElementById('q').addEventListener('input',function(e){");
        out.write("var s=e.target.value.toLowerCase();");
        out.write("document.querySelectorAll('.m').forEach(function(el){");
        out.write("el.style.display=!s||el.textContent.toLowerCase().indexOf(s)!==-1?'':'none';");
        out.write("});});</script></body></html>");
        out.flush();
    }

    public static void writeZipArchive(
            OutputStream out,
            String chatTitle,
            long dialogId,
            List<ExportedMessage> messages,
            long exportedAtMs,
            TimeZone timeZone) throws IOException {
        writeZipArchive(out, chatTitle, dialogId, messages, exportedAtMs, timeZone,
                ChatExportOptions.ExportFormat.HTML_AND_JSON);
    }

    public static void writeZipArchive(
            OutputStream out,
            String chatTitle,
            long dialogId,
            List<ExportedMessage> messages,
            long exportedAtMs,
            TimeZone timeZone,
            ChatExportOptions.ExportFormat format) throws IOException {
        ChatExportOptions.ExportFormat eff = format != null ? format : ChatExportOptions.ExportFormat.HTML_AND_JSON;
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            if (eff.includesHtml()) {
                zos.putNextEntry(new ZipEntry("index.html"));
                BufferedWriter htmlWriter = new BufferedWriter(
                        new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
                writeHtml(htmlWriter, chatTitle, dialogId, messages, timeZone);
                htmlWriter.flush();
                zos.closeEntry();
            }

            if (eff.includesJson()) {
                zos.putNextEntry(new ZipEntry("messages.json"));
                BufferedWriter jsonWriter = new BufferedWriter(
                        new OutputStreamWriter(zos, StandardCharsets.UTF_8), STREAM_BUF_CHARS);
                writeJson(jsonWriter, chatTitle, dialogId, messages, exportedAtMs);
                jsonWriter.flush();
                zos.closeEntry();
            }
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
            List<ExportedMessage> messages,
            ChatExportOptions.ExportFormat format) {
        final long nowMs = System.currentTimeMillis();
        final TimeZone tz = MessageTimeConfig.resolveTimeZone();
        DownloadsFileWriter.WriteResult<Void> res = DownloadsFileWriter.writeStream(
                ctx, fileName, "application/zip", os -> {
                    writeZipArchive(os, chatTitle, dialogId, messages, nowMs, tz, format);
                    return null;
                });
        return res != null ? res.displayPath : null;
    }
}
