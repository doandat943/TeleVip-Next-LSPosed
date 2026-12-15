package com.magiii.televipnext.features.messages.menu;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.telegram.virtuals.actionbar.Theme;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.components.UiVectorIcons;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
/**
 * Inspects any Telegram message to present structured metadata (IDs, timestamps, file name,
 * MIME type, media resolution, duration, calculated average bitrate, size) and a sanitized
 * searchable Raw JSON view with opt-in reveal for access hashes and file references.
 */
public final class MessageInspector {

    private static final int MAX_JSON_DEPTH = 4;
    private static final int MAX_COLLECTION_ITEMS = 40;
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String[][] ACCESS_HASH_OWNERS = {
            {ClassNames.TLRPC_USER, "TLRPC$User"},
            {ClassNames.TLRPC_CHAT, "TLRPC$Chat"},
            {ClassNames.TLRPC_PHOTO, "TLRPC$Photo"},
            {ClassNames.TLRPC_DOCUMENT, "TLRPC$Document"},
            {ClassNames.TLRPC_INPUT_USER, "TLRPC$InputUser"},
            {ClassNames.TLRPC_ENCRYPTED_CHAT, "TLRPC$EncryptedChat"},
            {ClassNames.TL_INPUT_ENCRYPTED_CHAT, "TLRPC$TL_inputEncryptedChat"},
            {"org.telegram.tgnet.TLRPC$InputPeer", "TLRPC$InputPeer"},
            {"org.telegram.tgnet.TLRPC$InputChannel", "TLRPC$InputChannel"}
    };

    public static final class Details {
        public int messageId;
        public long dialogId;
        public long senderId;
        public int dateSec;
        public int editDateSec;
        public String fileName = "";
        public String mimeType = "";
        public int width;
        public int height;
        public double durationSec;
        public long fileSizeBytes;
        public int dcId;

        public long computeAverageBitrateKbps() {
            return computeBitrateKbps(fileSizeBytes, durationSec);
        }
    }

    private MessageInspector() {}

    /**
     * Pure-Java average bitrate estimator (kbps) from file size in bytes and duration in seconds.
     */
    public static long computeBitrateKbps(long fileSizeBytes, double durationSec) {
        if (fileSizeBytes <= 0L || Double.isNaN(durationSec) || Double.isInfinite(durationSec) || durationSec <= 0.1d) {
            return 0L;
        }
        return Math.round((fileSizeBytes * 8.0d) / (durationSec * 1000.0d));
    }

    /**
     * Pure-Java JSON sanitizer that converts an arbitrary TL object graph into pretty JSON while
     * redacting {@code access_hash} and {@code file_reference} unless {@code includeSecrets} is true.
     */
    public static String serializeObjectToJson(Object root, boolean includeSecrets) {
        if (root == null) return "{}";
        IdentityHashMap<Object, Boolean> visited = new IdentityHashMap<>();
        JsonElement el = toJsonElement(root, 0, includeSecrets, visited);
        return PRETTY_GSON.toJson(el);
    }

    private static JsonElement toJsonElement(
            Object obj, int depth, boolean includeSecrets, IdentityHashMap<Object, Boolean> visited) {
        if (obj == null) return JsonNull.INSTANCE;
        if (obj instanceof String) return new JsonPrimitive((String) obj);
        if (obj instanceof Number) return new JsonPrimitive((Number) obj);
        if (obj instanceof Boolean) return new JsonPrimitive((Boolean) obj);
        if (obj instanceof Character) return new JsonPrimitive(String.valueOf(obj));
        if (obj instanceof byte[]) {
            byte[] bytes = (byte[]) obj;
            return new JsonPrimitive("<bytes[" + bytes.length + "]>");
        }
        if (depth >= MAX_JSON_DEPTH) {
            return new JsonPrimitive(obj.getClass().getSimpleName());
        }
        if (visited.containsKey(obj)) {
            return new JsonPrimitive("<circular:" + obj.getClass().getSimpleName() + ">");
        }
        visited.put(obj, Boolean.TRUE);
        try {
            if (obj instanceof List<?>) {
                List<?> list = (List<?>) obj;
                JsonArray arr = new JsonArray();
                int limit = Math.min(list.size(), MAX_COLLECTION_ITEMS);
                for (int i = 0; i < limit; i++) {
                    arr.add(toJsonElement(list.get(i), depth + 1, includeSecrets, visited));
                }
                if (list.size() > limit) {
                    arr.add("... +" + (list.size() - limit) + " more");
                }
                return arr;
            }
            if (obj instanceof Map<?, ?>) {
                Map<?, ?> map = (Map<?, ?>) obj;
                JsonObject jo = new JsonObject();
                int count = 0;
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    if (count++ >= MAX_COLLECTION_ITEMS) break;
                    jo.add(String.valueOf(e.getKey()), toJsonElement(e.getValue(), depth + 1, includeSecrets, visited));
                }
                return jo;
            }

            JsonObject jo = new JsonObject();
            jo.addProperty("_type", obj.getClass().getSimpleName());
            for (Class<?> cur = obj.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                for (Field f : cur.getDeclaredFields()) {
                    int mod = f.getModifiers();
                    if (Modifier.isStatic(mod) || Modifier.isTransient(mod) || f.isSynthetic()) continue;
                    String fname = f.getName();
                    if (jo.has(fname)) continue;
                    try {
                        f.setAccessible(true);
                        Object val = f.get(obj);
                        if (val == null) continue;
                        if (!includeSecrets && isSensitiveField(obj, f)) {
                            jo.addProperty(fname, "[REDACTED]");
                        } else if (val instanceof byte[] && !includeSecrets) {
                            jo.addProperty(fname, "[REDACTED bytes(" + ((byte[]) val).length + ")]");
                        } else {
                            jo.add(fname, toJsonElement(val, depth + 1, includeSecrets, visited));
                        }
                    } catch (Throwable ignored) {}
                }
            }
            return jo;
        } finally {
            visited.remove(obj);
        }
    }

    static boolean isSensitiveField(Object owner, Field field) {
        if (field == null) return false;
        if (isSensitiveFieldName(field.getName())) return true;
        if (owner == null) return false;
        Class<?> fType = field.getType();
        if (fType != long.class && fType != Long.class) return false;
        Class<?> ownerCls = owner.getClass();
        for (String[] entry : ACCESS_HASH_OWNERS) {
            Class<?> tlBase = ClassLoad.getClass(entry[0], Utils.classLoader, false);
            if (tlBase == null || !tlBase.isInstance(owner)) continue;
            Field resolved = MappedReflect.resolveField(ownerCls, entry[1], "access_hash");
            if (isSensitiveMappedAccessHash(owner, field, tlBase, resolved)) {
                return true;
            }
        }
        return false;
    }

    static boolean isSensitiveMappedAccessHash(
            Object owner, Field field, Class<?> tlBase, Field resolvedAccessHashField) {
        if (owner == null || field == null || tlBase == null || resolvedAccessHashField == null) {
            return false;
        }
        if (!tlBase.isInstance(owner)) return false;
        Class<?> fType = field.getType();
        if (fType != long.class && fType != Long.class) return false;
        return field.equals(resolvedAccessHashField);
    }

    static boolean isSensitiveFieldName(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("access_hash") || lower.contains("file_reference")
                || lower.contains("auth_key") || lower.contains("secret");
    }

    public static Details extractDetails(int account, Object rawMsgObj, long dialogId) {
        Details d = new Details();
        d.dialogId = dialogId;
        if (rawMsgObj == null) return d;
        Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
        if (owner == null) return d;

        d.messageId = MappedReflect.getInt(owner, "TLRPC$Message", "id", 0);
        d.dateSec = MappedReflect.getInt(owner, "TLRPC$Message", "date", 0);
        d.editDateSec = MappedReflect.getInt(owner, "TLRPC$Message", "edit_date", 0);

        Object fromId = MappedReflect.getObject(owner, "TLRPC$Message", "from_id");
        if (fromId != null) {
            long uid = MappedReflect.getLong(fromId, "TLRPC$Peer", "user_id", 0L);
            long cid = MappedReflect.getLong(fromId, "TLRPC$Peer", "channel_id", 0L);
            d.senderId = uid != 0L ? uid : (cid != 0L ? -cid : 0L);
        }

        Object media = MappedReflect.getObject(owner, "TLRPC$Message", "media");
        if (media != null) {
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null) {
                d.mimeType = safeStr(MappedReflect.getString(doc, "TLRPC$Document", "mime_type"));
                d.fileSizeBytes = MappedReflect.getLong(doc, "TLRPC$Document", "size", 0L);
                d.dcId = MappedReflect.getInt(doc, "TLRPC$Document", "dc_id", 0);
                Object attrs = MappedReflect.getObject(doc, "TLRPC$Document", "attributes");
                if (attrs instanceof List<?>) {
                    for (Object attr : (List<?>) attrs) {
                        if (attr == null) continue;
                        String fn = MappedReflect.getStringOrEmpty(attr, null, "file_name");
                        if (!fn.isEmpty()) d.fileName = fn;
                        int w = MappedReflect.getInt(attr, "w", 0);
                        int h = MappedReflect.getInt(attr, "h", 0);
                        if (w > 0 && h > 0) {
                            d.width = w;
                            d.height = h;
                        }
                        double dur = readDoubleOrIntField(attr, "duration");
                        if (dur > 0d) d.durationSec = dur;
                    }
                }
            }
            Object photo = MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo");
            if (photo != null) {
                d.dcId = MappedReflect.getInt(photo, "TLRPC$Photo", "dc_id", d.dcId);
                Object sizes = MappedReflect.getObject(photo, "TLRPC$Photo", "sizes");
                if (sizes instanceof List<?>) {
                    for (Object sz : (List<?>) sizes) {
                        if (sz == null) continue;
                        int w = MappedReflect.getInt(sz, "w", 0);
                        int h = MappedReflect.getInt(sz, "h", 0);
                        if (w * h > d.width * d.height) {
                            d.width = w;
                            d.height = h;
                        }
                        int bytes = MappedReflect.getInt(sz, "size", 0);
                        if (bytes > d.fileSizeBytes) d.fileSizeBytes = bytes;
                    }
                }
            }
        }

        if (d.fileSizeBytes <= 0L) {
            File local = ForwardAsCopyHelper.resolveLocalMediaFile(account, rawMsgObj);
            if (local != null && local.exists()) {
                d.fileSizeBytes = local.length();
                if (d.fileName.isEmpty()) d.fileName = local.getName();
            }
        }
        return d;
    }

    public static void showInspectorSheet(Activity activity, int account, Object rawMsgObj, long dialogId) {
        if (activity == null || activity.isFinishing() || rawMsgObj == null) return;
        try {
            UiDesign.Palette p = UiDesign.Palette.of(Theme.isLight());
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();

            Details d = extractDetails(account, rawMsgObj, dialogId);
            Object owner = MappedReflect.getObject(rawMsgObj, "MessageObject", "messageOwner");
            final Object jsonTarget = owner != null ? owner : rawMsgObj;
            final boolean[] revealSecrets = {false};

            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.MsgMenuDetailsTitle), 0.88f, 660)
                    .setFixedHeight(true);
            sheet.enableKeyboardInsets();
            LinearLayout content = sheet.content;
            int pad = UiSheetComponents.dp(activity, 14);

            // 1. Structured Details Card
            LinearLayout detailsCard = UiSheetComponents.createCard(activity, p);
            detailsCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.MsgMenuDetailsSummary),
                    Color.rgb(90, 145, 255), UiVectorIcons.ICON_MESSAGES));

            StringBuilder summary = new StringBuilder();
            summary.append(Translator.get(Keys.MsgMenuInspectorMessageId)).append(": ").append(d.messageId);
            if (d.dialogId != 0L) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorChatId)).append(": ").append(d.dialogId);
            if (d.senderId != 0L) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorSenderId)).append(": ").append(d.senderId);
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Translator.getCurrentLocale());
            if (d.dateSec > 0) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorDate)).append(": ").append(sdf.format(new Date(d.dateSec * 1000L)));
            if (d.editDateSec > 0) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorEdited)).append(": ").append(sdf.format(new Date(d.editDateSec * 1000L)));
            if (d.dcId > 0) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorDc)).append(": ").append(d.dcId);
            if (!d.fileName.isEmpty()) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorFile)).append(": ").append(d.fileName);
            if (!d.mimeType.isEmpty()) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorMime)).append(": ").append(d.mimeType);
            if (d.width > 0 && d.height > 0) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorResolution)).append(": ").append(d.width).append('×').append(d.height);
            if (d.durationSec > 0d) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorDuration)).append(": ").append(String.format(Locale.US, "%.1fs", d.durationSec));
            if (d.fileSizeBytes > 0L) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorSize)).append(": ").append(formatBytes(d.fileSizeBytes));
            long kbps = d.computeAverageBitrateKbps();
            if (kbps > 0L) summary.append('\n').append(Translator.get(Keys.MsgMenuInspectorAvgBitrate)).append(": ~").append(kbps).append(" kbps");

            final String summaryText = summary.toString();
            TextView detailsTv = new TextView(activity);
            detailsTv.setText(summaryText);
            detailsTv.setTextColor(p.textPrimary);
            detailsTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            detailsTv.setLineSpacing(UiSheetComponents.dp(activity, 2.5f), 1f);
            detailsTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            detailsTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            detailsTv.setTextIsSelectable(true);
            detailsTv.setPadding(pad, UiSheetComponents.dp(activity, 8), pad, UiSheetComponents.dp(activity, 12));
            detailsCard.addView(detailsTv, UiSheetComponents.matchWrap());
            content.addView(detailsCard, UiSheetComponents.matchWrap());

            // 2. Raw JSON Card with Search + Redaction Toggle + Copy
            LinearLayout jsonCard = UiSheetComponents.createCard(activity, p);
            jsonCard.addView(UiSheetComponents.createSectionHeaderRow(
                    activity, p, mediumTf, Translator.get(Keys.MsgMenuDetailsRawJson),
                    Color.rgb(42, 196, 155), UiVectorIcons.ICON_CODE));

            final String[] fullJson = {serializeObjectToJson(jsonTarget, false)};

            TextView jsonTv = new TextView(activity);
            jsonTv.setTypeface(Typeface.MONOSPACE);
            jsonTv.setTextColor(p.textPrimary);
            jsonTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            jsonTv.setTextDirection(View.TEXT_DIRECTION_LTR);
            jsonTv.setGravity(Gravity.LEFT);
            jsonTv.setTextIsSelectable(true);
            jsonTv.setPadding(pad, UiSheetComponents.dp(activity, 8), pad, UiSheetComponents.dp(activity, 12));
            jsonTv.setText(fullJson[0]);

            EditText searchEt = UiSheetComponents.createInput(
                    activity, p, rtl, Translator.get(Keys.MsgMenuDetailsSearchJson));
            searchEt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            searchEt.setMinimumHeight(UiSheetComponents.dp(activity, 44));

            Runnable applyFilter = () -> {
                String q = searchEt.getText() != null ? searchEt.getText().toString().trim().toLowerCase(Locale.ROOT) : "";
                if (q.isEmpty()) {
                    jsonTv.setText(fullJson[0]);
                    return;
                }
                StringBuilder filtered = new StringBuilder();
                for (String line : fullJson[0].split("\n")) {
                    if (line.toLowerCase(Locale.ROOT).contains(q)) {
                        filtered.append(line).append('\n');
                    }
                }
                jsonTv.setText(filtered.length() > 0 ? filtered.toString().trim() : "{}");
            };

            searchEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) { applyFilter.run(); }
            });

            UiSheetComponents.addToggleRow(activity, p, null, rtl, jsonCard,
                    Translator.get(Keys.MsgMenuDetailsRevealHashes),
                    Translator.get(Keys.MsgMenuDetailsRevealHashesDesc),
                    () -> revealSecrets[0],
                    v -> {
                        revealSecrets[0] = v;
                        fullJson[0] = serializeObjectToJson(jsonTarget, v);
                        applyFilter.run();
                    },
                    null, true);
            LinearLayout.LayoutParams searchLp = UiSheetComponents.matchWrap();
            searchLp.setMargins(pad, UiSheetComponents.dp(activity, 8), pad, UiSheetComponents.dp(activity, 6));
            jsonCard.addView(searchEt, searchLp);

            LinearLayout btnRow = new LinearLayout(activity);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            btnRow.setPadding(pad, UiSheetComponents.dp(activity, 4), pad, UiSheetComponents.dp(activity, 6));

            TextView copyDetailsBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.MsgMenuDetailsCopySummary),
                    UiSheetComponents.BUTTON_SECONDARY);
            copyDetailsBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
            copyDetailsBtn.setOnClickListener(v -> {
                if (AndroidHelpers.copyToClipboard(activity, "details", summaryText)) {
                    sheet.showToast(Translator.get(Keys.Copied, Translator.get(Keys.MsgMenuDetailsSummary)));
                }
            });

            TextView copyJsonBtn = UiSheetComponents.createActionButton(
                    activity, p, mediumTf,
                    Translator.get(Keys.MsgMenuDetailsCopyJson),
                    UiSheetComponents.BUTTON_PRIMARY);
            copyJsonBtn.setTextColor(p.tokens.onAccentText);
            copyJsonBtn.setMinimumHeight(UiSheetComponents.dp(activity, 42));
            copyJsonBtn.setOnClickListener(v -> {
                if (AndroidHelpers.copyToClipboard(activity, "details", fullJson[0])) {
                    sheet.showToast(Translator.get(Keys.Copied, "JSON"));
                }
            });

            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp1.setMarginEnd(UiSheetComponents.dp(activity, 8));
            btnRow.addView(copyDetailsBtn, lp1);
            btnRow.addView(copyJsonBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            jsonCard.addView(btnRow, UiSheetComponents.matchWrap());
            jsonCard.addView(jsonTv, UiSheetComponents.matchWrap());

            content.addView(jsonCard, UiSheetComponents.topMarginLp(activity, 12));
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static String safeStr(String s) {
        return s != null ? s : "";
    }

    private static double readDoubleOrIntField(Object obj, String name) {
        try {
            Field f = obj.getClass().getField(name);
            Object v = f.get(obj);
            return v instanceof Number ? ((Number) v).doubleValue() : 0d;
        } catch (Throwable ignored) {
            return 0d;
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0d);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0d * 1024.0d));
    }
}
