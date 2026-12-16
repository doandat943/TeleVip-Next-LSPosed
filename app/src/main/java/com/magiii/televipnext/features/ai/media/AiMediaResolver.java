package com.magiii.televipnext.features.ai.media;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.io.File;
import java.util.Locale;

/**
 * Shared media file &amp; metadata resolver for Vision OCR and Voice STT, delegating local file
 * lookup to {@link VaultMediaStore#resolveLocalMediaFile(int, Object)}.
 */
public final class AiMediaResolver {

    private AiMediaResolver() {}

    /**
     * Resolves the local downloaded media file backing {@code rawTlMsg}. Call off the UI thread.
     */
    public static File resolveMediaFile(int account, Object rawTlMsg) {
        return VaultMediaStore.resolveLocalMediaFile(account, rawTlMsg);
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
            if (isSupportedImagePath(attachPath)) {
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

    public static boolean isSupportedImagePath(String pathOrName) {
        if (pathOrName == null || pathOrName.trim().isEmpty()) return false;
        String lower = pathOrName.trim().toLowerCase(Locale.US);
        return lower.endsWith(".jpg")
                || lower.endsWith(".jpeg")
                || lower.endsWith(".png")
                || lower.endsWith(".webp");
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
