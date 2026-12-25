package com.magiii.televipnext.features.messages.forward;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.chats.ForumTopicsHelper;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

/**
 * Direct peer sending &amp; copy-forward actions invoked by external features
 * (Repeat +1, Save to Saved Messages, Forward Without Quote, Auto-Forward, Auto-Reply, Vault, and Message Inspector).
 */
public final class ForwardPeerActions {

    static final int LOCAL_MEDIA_NONE = 0;
    static final int LOCAL_MEDIA_PHOTO = 1;
    static final int LOCAL_MEDIA_VIDEO = 2;
    static final int LOCAL_MEDIA_VOICE = 3;
    static final int LOCAL_MEDIA_DOCUMENT = 4;

    private ForwardPeerActions() {}

    public static boolean copyMessageToPeer(
            int account, Object rawMsgObj, long targetPeer, boolean hideCaption) {
        return copyMessageToPeer(account, rawMsgObj, targetPeer, 0L, hideCaption);
    }

    public static boolean copyMessageToPeer(
            int account, Object rawMsgObj, long targetPeer, long targetTopicId, boolean hideCaption) {
        return copyMessageOrAlbumToPeer(account, null, rawMsgObj, targetPeer, targetTopicId, true, hideCaption, false);
    }

    public static boolean copyMessageToPeer(
            int account, Object rawMsgObj, long targetPeer,
            boolean removeQuote, boolean hideCaption, boolean silent) {
        return copyMessageOrAlbumToPeer(account, null, rawMsgObj, targetPeer, 0L, removeQuote, hideCaption, silent);
    }

    public static boolean copyMessageOrAlbumToPeer(
            int account, Object chatFrag, Object rawMsgObj, long targetPeer, boolean hideCaption) {
        return copyMessageOrAlbumToPeer(account, chatFrag, rawMsgObj, targetPeer, 0L, true, hideCaption, false);
    }

    public static boolean copyMessageOrAlbumToPeer(
            int account, Object chatFrag, Object rawMsgObj, long targetPeer,
            boolean removeQuote, boolean hideCaption, boolean silent) {
        return copyMessageOrAlbumToPeer(account, chatFrag, rawMsgObj, targetPeer, 0L, removeQuote, hideCaption, silent);
    }

    public static boolean copyMessageOrAlbumToPeer(
            int account, Object chatFrag, Object rawMsgObj, long targetPeer, long targetTopicId,
            boolean removeQuote, boolean hideCaption, boolean silent) {
        if (rawMsgObj == null || targetPeer == 0L) return false;
        try {
            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass == null) return false;
            Object smh = ForwardSendBridge.getSendMessagesHelperInstance(smhClass, account);
            if (smh == null) return false;
            List<Object> items = collectAlbumFromChatFragment(chatFrag, rawMsgObj);
            if (items.isEmpty()) items = Collections.singletonList(rawMsgObj);
            boolean restricted = ForwardAsCopyHelper.isRestrictedBucket(items, account);
            boolean notify = !silent;
            Object replyToTopMsg = targetTopicId > 0L
                    ? ForumTopicsHelper.buildSyntheticTopicReplyMessage(account, rawMsgObj, targetPeer, targetTopicId)
                    : null;
            if (!removeQuote && !restricted && replyToTopMsg == null
                    && invokeNativeForwardList(smh, smhClass, items, targetPeer, hideCaption, notify)) {
                return true;
            }
            ForwardAttributionFormatter.Config attrCfg = removeQuote
                    ? new ForwardAttributionFormatter.Config(false, false, false, false, false, false, false, 0, 0, 0, 0)
                    : ForwardAttributionConfig.load();
            ForwardOptions opts = new ForwardOptions(
                    smh, account, targetPeer, removeQuote, hideCaption, notify,
                    0, 0, replyToTopMsg, 0L, !restricted, false, attrCfg);
            ForwardAsCopyHelper.sendCopies(items, opts);
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public static boolean sendPlainTextToPeer(int account, long targetPeer, String text, boolean notify) {
        if (targetPeer == 0L || text == null || text.isEmpty()) return false;
        try {
            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass == null) return false;
            Object smh = ForwardSendBridge.getSendMessagesHelperInstance(smhClass, account);
            if (smh == null) return false;
            return ForwardSendBridge.sendTextParams(smh, text, targetPeer, null, 0L, null, null, notify, 0, 0);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public static boolean sendLocalContentToPeer(
            int account,
            long targetPeer,
            File mediaFile,
            String text,
            String mediaSummary,
            boolean notify) {
        if (targetPeer == 0L) return false;
        try {
            Class<?> smhClass = ClassLoad.getClass(ClassNames.SEND_MESSAGES_HELPER, Utils.classLoader, false);
            if (smhClass == null) return false;
            Object smh = ForwardSendBridge.getSendMessagesHelperInstance(smhClass, account);
            if (smh == null) return false;
            return sendLocalContentInternal(smh, account, targetPeer, mediaFile, text, mediaSummary, notify);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    public static void prewarmLocalMediaThumbnailIfNeeded(File mediaFile, String mediaSummary) {
        if (mediaFile == null || !mediaFile.isFile()) return;
        if (classifyLocalMediaKind(mediaFile.getName(), mediaSummary) == LOCAL_MEDIA_VIDEO) {
            ForwardMediaDownloadQueue.ensureVideoThumbnail(mediaFile);
        }
    }

    public static File resolveLocalMediaFile(int account, Object rawMsgObj) {
        return ForwardAsCopyMediaResolver.resolveLocalMediaFile(account, rawMsgObj);
    }

    static int classifyLocalMediaKind(String fileName, String mediaSummary) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return LOCAL_MEDIA_NONE;
        }
        String lower = fileName.trim().toLowerCase(Locale.US);
        int dot = lower.lastIndexOf('.');
        String ext = dot >= 0 ? lower.substring(dot) : "";
        if (".jpg".equals(ext) || ".jpeg".equals(ext) || ".png".equals(ext) || ".bmp".equals(ext)) {
            return LOCAL_MEDIA_PHOTO;
        }
        if (".mp4".equals(ext) || ".m4v".equals(ext) || ".webm".equals(ext)
                || ".mkv".equals(ext) || ".mov".equals(ext)) {
            return LOCAL_MEDIA_VIDEO;
        }
        if (".ogg".equals(ext) || ".oga".equals(ext) || ".opus".equals(ext)) {
            return LOCAL_MEDIA_VOICE;
        }
        if (ext.isEmpty()) {
            String summary = mediaSummary != null ? mediaSummary.toLowerCase(Locale.US) : "";
            if (summary.contains("photo")) return LOCAL_MEDIA_PHOTO;
            if (summary.contains("video")) return LOCAL_MEDIA_VIDEO;
            if (summary.contains("voice")) return LOCAL_MEDIA_VOICE;
        }
        return LOCAL_MEDIA_DOCUMENT;
    }

    static List<Object> collectAlbumFromChatFragment(Object chatFrag, Object rawMsgObj) {
        if (rawMsgObj == null) return Collections.emptyList();
        Object owner = ForwardAsCopyHelper.getOwner(rawMsgObj);
        long groupedId = owner != null ? MappedReflect.getLong(owner, "TLRPC$Message", "grouped_id", 0L) : 0L;
        if (groupedId == 0L || chatFrag == null) {
            return Collections.singletonList(rawMsgObj);
        }
        long targetDialogId = ForwardAsCopyHelper.getMessageDialogId(rawMsgObj, owner);
        List<Object> bestMatch = null;
        for (Class<?> c = chatFrag.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (!List.class.isAssignableFrom(f.getType()) && f.getType() != Object.class) continue;
                Object val;
                try {
                    f.setAccessible(true);
                    val = f.get(chatFrag);
                } catch (Throwable ignored) {
                    continue;
                }
                if (!(val instanceof List<?>)) continue;
                List<?> list = (List<?>) val;
                if (list.size() < 2) continue;
                LinkedHashMap<Integer, Object> byId = new LinkedHashMap<>();
                List<Object> zeroIdExtras = null;
                boolean sawMessageType = false;
                for (int i = 0, n = list.size(); i < n; i++) {
                    Object el = list.get(i);
                    if (el == null) continue;
                    if (!sawMessageType) {
                        if (!rawMsgObj.getClass().isInstance(el) && ForwardAsCopyHelper.getOwner(el) == null) {
                            break;
                        }
                        sawMessageType = true;
                    }
                    Object elOwner = ForwardAsCopyHelper.getOwner(el);
                    if (elOwner == null) continue;
                    long gid = MappedReflect.getLong(elOwner, "TLRPC$Message", "grouped_id", 0L);
                    if (gid != groupedId) continue;
                    if (targetDialogId != 0L) {
                        long elDialogId = ForwardAsCopyHelper.getMessageDialogId(el, elOwner);
                        if (elDialogId != 0L && elDialogId != targetDialogId) continue;
                    }
                    int id = ForwardAsCopyHelper.extractMessageId(el);
                    if (id != 0) {
                        if (!byId.containsKey(id)) byId.put(id, el);
                    } else {
                        if (zeroIdExtras == null) zeroIdExtras = new ArrayList<>(2);
                        if (!zeroIdExtras.contains(el)) zeroIdExtras.add(el);
                    }
                    if (byId.size() + (zeroIdExtras != null ? zeroIdExtras.size() : 0) >= 20) break;
                }
                int total = byId.size() + (zeroIdExtras != null ? zeroIdExtras.size() : 0);
                if (total > 1 && (bestMatch == null || total > bestMatch.size())) {
                    List<Object> combined = new ArrayList<>(total);
                    combined.addAll(byId.values());
                    if (zeroIdExtras != null) combined.addAll(zeroIdExtras);
                    bestMatch = combined;
                }
            }
        }
        if (bestMatch == null || bestMatch.size() <= 1) {
            return Collections.singletonList(rawMsgObj);
        }
        int selfId = ForwardAsCopyHelper.extractMessageId(rawMsgObj);
        if (selfId != 0) {
            boolean hasSelf = false;
            for (Object item : bestMatch) {
                if (ForwardAsCopyHelper.extractMessageId(item) == selfId) {
                    hasSelf = true;
                    break;
                }
            }
            if (!hasSelf) bestMatch.add(rawMsgObj);
        } else if (!bestMatch.contains(rawMsgObj)) {
            bestMatch.add(rawMsgObj);
        }
        bestMatch.sort((a, b) -> Integer.compare(
                ForwardAsCopyHelper.extractMessageId(a), ForwardAsCopyHelper.extractMessageId(b)));
        return bestMatch;
    }

    private static boolean sendLocalContentInternal(
            Object smh, int account, long targetPeer, File mediaFile,
            String text, String mediaSummary, boolean notify) {
        String cleanText = text != null ? text.trim() : "";
        String caption = cleanText.isEmpty() ? null : cleanText;
        if (mediaFile == null || !mediaFile.isFile() || mediaFile.length() <= 0L) {
            return !cleanText.isEmpty()
                    && ForwardSendBridge.sendTextParams(smh, cleanText, targetPeer, null, 0L, null, null, notify, 0, 0);
        }
        String mime = VaultMediaStore.guessMimeType(mediaFile.getName());
        ForwardOptions opts = new ForwardOptions(
                smh, account, targetPeer, true, false, notify, 0, 0, null, 0L, false, false, null);
        int kind = classifyLocalMediaKind(mediaFile.getName(), mediaSummary);
        switch (kind) {
            case LOCAL_MEDIA_PHOTO:
                if (ForwardSendBridge.sendPhotoFile(account, mediaFile, targetPeer, null, 0L, caption, null, notify, 0, 0)) {
                    return true;
                }
                if (ForwardSendBridge.sendSingleFileAsMedia(
                        account, mediaFile, false, false, targetPeer, null, 0L, caption, null, false, notify, 0, 0)) {
                    return true;
                }
                return ForwardSendBridge.sendDocumentFileFallback(account, mediaFile, mime, targetPeer, null, caption, notify);
            case LOCAL_MEDIA_VIDEO:
                if (ForwardSendBridge.sendVideoFileAsCopy(smh, null, mediaFile, opts, caption, null, false)) {
                    return true;
                }
                if (ForwardSendBridge.sendSingleFileAsMedia(
                        account, mediaFile, true, false, targetPeer, null, 0L, caption, null, false, notify, 0, 0)) {
                    return true;
                }
                return ForwardSendBridge.sendDocumentFileFallback(account, mediaFile, mime, targetPeer, null, caption, notify);
            case LOCAL_MEDIA_VOICE:
                if (ForwardSendBridge.sendVoiceFileAsCopy(smh, null, mediaFile, opts, caption, null)) {
                    return true;
                }
                return ForwardSendBridge.sendDocumentFileFallback(account, mediaFile, mime, targetPeer, null, caption, notify);
            case LOCAL_MEDIA_DOCUMENT:
            default:
                if (ForwardSendBridge.sendDocumentFileFallback(account, mediaFile, mime, targetPeer, null, caption, notify)) {
                    return true;
                }
                return ForwardSendBridge.sendSingleFileAsMedia(
                        account, mediaFile, false, true, targetPeer, null, 0L, caption, null, false, notify, 0, 0);
        }
    }

    private static boolean invokeNativeForwardList(
            Object smh, Class<?> smhClass, List<Object> rawMsgs, long targetPeer, boolean hideCaption, boolean notify) {
        if (rawMsgs == null || rawMsgs.isEmpty()) return false;
        try {
            String fwdName = Obfuscate.getMethodName("SendMessagesHelper", "sendMessageForward");
            if (ForwardAsCopyAttribution.isEmptyStr(fwdName) || "sendMessageForward".equals(fwdName)) {
                fwdName = "sendMessage";
            }
            Method best = null;
            for (Method m : smhClass.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || !fwdName.equals(m.getName())) continue;
                Class<?>[] pt = m.getParameterTypes();
                if (pt.length >= 5 && pt[0] == ArrayList.class && pt[1] == long.class
                        && pt[2] == boolean.class && pt[3] == boolean.class && pt[4] == boolean.class) {
                    if (best == null || pt.length < best.getParameterTypes().length) {
                        best = m;
                    }
                }
            }
            if (best == null) return false;
            Class<?>[] pt = best.getParameterTypes();
            Object[] args = new Object[pt.length];
            args[0] = new ArrayList<>(rawMsgs);
            args[1] = targetPeer;
            args[2] = Boolean.FALSE;
            args[3] = hideCaption;
            args[4] = notify;
            for (int i = 5; i < pt.length; i++) {
                if (pt[i] == int.class) args[i] = 0;
                else if (pt[i] == long.class) args[i] = 0L;
                else if (pt[i] == boolean.class) args[i] = Boolean.FALSE;
            }
            final Method targetMethod = best;
            ForwardAsCopyHelper.runWithBypassIntercept(() -> {
                try {
                    targetMethod.setAccessible(true);
                    targetMethod.invoke(smh, args);
                } catch (Throwable t) {
                    Logger.e(t);
                }
            });
            return true;
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }
}
