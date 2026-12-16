package com.magiii.televipnext.features.ai.media;

import android.graphics.Bitmap;

import com.magiii.televipnext.features.vault.VaultMediaStore;
import com.magiii.televipnext.telegram.virtuals.messenger.MessageObject;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.Base64;
import java.util.Locale;

/**
 * Vision / OCR image preprocessor built on {@link VaultMediaStore#decodeSampledBitmap}:
 * downscales images to at most {@value #MAX_EDGE_PX}px on the longest edge and iteratively
 * compresses JPEG payloads to stay under {@value #MAX_ENCODED_BYTES} bytes before Base64 encoding.
 */
public final class AiImagePreprocessor {

    public static final int MAX_EDGE_PX = 2048;
    public static final int MAX_ENCODED_BYTES = 3_500_000;
    public static final int INITIAL_JPEG_QUALITY = 88;
    public static final int MIN_JPEG_QUALITY = 40;

    public static final class ImagePayload {
        public final String base64;
        public final String mimeType;

        public ImagePayload(String base64, String mimeType) {
            this.base64 = base64;
            this.mimeType = mimeType != null ? mimeType : "image/jpeg";
        }
    }

    private AiImagePreprocessor() {}

    // =========================================================================
    // Pure-Java validation & scaling math (JVM unit-testable)
    // =========================================================================

    public static boolean isSupportedImagePath(String pathOrName) {
        if (pathOrName == null || pathOrName.trim().isEmpty()) return false;
        String lower = pathOrName.trim().toLowerCase(Locale.US);
        return lower.endsWith(".jpg")
                || lower.endsWith(".jpeg")
                || lower.endsWith(".png")
                || lower.endsWith(".webp");
    }

    /**
     * Computes scaled dimensions fitting within {@code maxEdge} while preserving aspect ratio
     * and never upscaling smaller images. Returns {@code [targetW, targetH]}.
     */
    public static int[] computeTargetDimensions(int srcW, int srcH, int maxEdge) {
        if (srcW <= 0 || srcH <= 0 || maxEdge <= 0) {
            return new int[]{Math.max(1, srcW), Math.max(1, srcH)};
        }
        int longest = Math.max(srcW, srcH);
        if (longest <= maxEdge) {
            return new int[]{srcW, srcH};
        }
        double scale = (double) maxEdge / (double) longest;
        int w = Math.max(1, (int) Math.round(srcW * scale));
        int h = Math.max(1, (int) Math.round(srcH * scale));
        return new int[]{w, h};
    }

    public static int nextLowerQuality(int currentQuality) {
        int next = currentQuality - 12;
        return Math.max(MIN_JPEG_QUALITY, next);
    }

    // =========================================================================
    // Runtime Bitmap preprocessing & Message image lookup
    // =========================================================================

    public static File resolveImageFileForMessage(Object rawMessageObject, int account) {
        if (rawMessageObject == null) return null;
        try {
            MessageObject msgObj = new MessageObject(rawMessageObject);
            TLRPC.Message owner = msgObj.getMessageOwner();
            Object rawTlMsg = owner != null ? owner.get_Message() : null;
            if (rawTlMsg == null) return null;
            File f = AiMediaResolver.resolveMediaFile(account, rawTlMsg);
            if (f != null && f.isFile() && f.length() > 0L && isSupportedImagePath(f.getName())) {
                return f;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static ImagePayload extractBase64ForMessage(Object rawMessageObject, int account) {
        return encodeFileToBase64Jpeg(resolveImageFileForMessage(rawMessageObject, account));
    }

    public static ImagePayload encodeFileToBase64Jpeg(File imageFile) {
        if (imageFile == null || !imageFile.isFile() || imageFile.length() <= 0L) return null;
        Bitmap decoded = null;
        Bitmap scaled = null;
        try {
            decoded = VaultMediaStore.decodeSampledBitmap(imageFile.getAbsolutePath(), MAX_EDGE_PX);
            if (decoded == null) return null;

            Bitmap work = decoded;
            int[] target = computeTargetDimensions(decoded.getWidth(), decoded.getHeight(), MAX_EDGE_PX);
            if (target[0] < decoded.getWidth() || target[1] < decoded.getHeight()) {
                scaled = Bitmap.createScaledBitmap(decoded, target[0], target[1], true);
                if (scaled != null) work = scaled;
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream(256 * 1024);
            int quality = INITIAL_JPEG_QUALITY;
            byte[] jpegBytes;
            while (true) {
                bos.reset();
                work.compress(Bitmap.CompressFormat.JPEG, quality, bos);
                jpegBytes = bos.toByteArray();
                if (jpegBytes.length <= MAX_ENCODED_BYTES || quality <= MIN_JPEG_QUALITY) {
                    break;
                }
                quality = nextLowerQuality(quality);
            }
            if (jpegBytes.length == 0) return null;
            String b64 = Base64.getEncoder().encodeToString(jpegBytes);
            return new ImagePayload(b64, "image/jpeg");
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (scaled != null && scaled != decoded && !scaled.isRecycled()) {
                try { scaled.recycle(); } catch (Throwable ignored) {}
            }
            if (decoded != null && !decoded.isRecycled()) {
                try { decoded.recycle(); } catch (Throwable ignored) {}
            }
        }
    }
}
