package com.magiii.televipnext.features.ai.media;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.virtuals.messenger.FileLoader;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.io.File;
import java.util.Locale;

/**
 * Shared media file &amp; metadata resolver for Vision OCR and Voice STT, kept cleanly inside
 * {@code features.ai.media} with zero reverse dependencies on {@code features.ai.hooks}.
 */
public final class AiMediaResolver {

    private AiMediaResolver() {}

    /**
     * Resolves the local downloaded media file backing {@code rawTlMsg} ({@code attachPath} or
     * {@link FileLoader#getPathToMessage(Object)}). Call off the UI thread.
     */
    public static File resolveMediaFile(int account, Object rawTlMsg) {
        if (rawTlMsg == null) return null;
        try {
            String ap = MappedReflect.getString(rawTlMsg, "TLRPC$Message", "attachPath");
            if (ap != null && !ap.isEmpty()) {
                File f = new File(ap);
                if (f.isFile() && f.length() > 0L) return f;
            }
        } catch (Throwable ignored) {}
        try {
            FileLoader fl = FileLoader.getInstance(account);
            if (fl != null) {
                File f = fl.getPathToMessage(rawTlMsg);
                if (f != null && f.isFile() && f.length() > 0L) return f;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Fast, zero-disk-I/O check determining whether {@code rawMessageObject} carries a photo or
     * supported static image document ({@code image/jpeg}, {@code image/png}, {@code image/webp}).
     * Safe to invoke on the UI thread when opening message context menus.
     */
    public static boolean hasInspectableImageMetadata(Object rawMessageObject) {
        if (rawMessageObject == null) return false;
        try {
            MessageObject msgObj = new MessageObject(rawMessageObject);
            TLRPC.Message owner = msgObj.getMessageOwner();
            Object rawTlMsg = owner != null ? owner.get_Message() : null;
            if (rawTlMsg == null) return false;

            String attachPath = MappedReflect.getString(rawTlMsg, "TLRPC$Message", "attachPath");
            if (AiImagePreprocessor.isSupportedImagePath(attachPath)) {
                return true;
            }

            Object media = MappedReflect.getObject(rawTlMsg, "TLRPC$Message", "media");
            if (media == null) return false;
            if (MappedReflect.getObject(media, "TLRPC$MessageMedia", "photo") != null) {
                return true;
            }
            Object doc = MappedReflect.getObject(media, "TLRPC$MessageMedia", "document");
            if (doc != null) {
                String mime = MappedReflect.getString(doc, "TLRPC$Document", "mime_type");
                if (isSupportedImageMime(mime)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public static boolean isSupportedImageMime(String mimeType) {
        if (mimeType == null || mimeType.trim().isEmpty()) return false;
        String lower = mimeType.trim().toLowerCase(Locale.US);
        return "image/jpeg".equals(lower)
                || "image/jpg".equals(lower)
                || "image/png".equals(lower)
                || "image/webp".equals(lower);
    }
}
