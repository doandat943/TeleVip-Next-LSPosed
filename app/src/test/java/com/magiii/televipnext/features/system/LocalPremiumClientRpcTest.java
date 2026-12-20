package com.magiii.televipnext.features.system;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalPremiumClientRpcTest {

    @Test
    public void shareThemeSynthesizesSuccessOnlyForNonFloodServerRejections() {
        assertTrue(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(400, "PREMIUM_ACCOUNT_REQUIRED"));
        assertTrue(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(403, "THEME_INVALID"));
        assertTrue(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(400, "STARS_GIFT_INVALID"));
        assertTrue(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(400, "DOCUMENT_INVALID"));

        assertFalse(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(-1000, "NETWORK_ERROR"));
        assertFalse(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(0, "PREMIUM_ACCOUNT_REQUIRED"));
        assertFalse(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(420, "FLOOD_WAIT_30"));
        assertFalse(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(400, "FLOOD_PREMIUM_WAIT"));
        assertFalse(LocalPremiumClientRpc.shouldSynthesizeShareThemeSuccess(500, "INTERNAL_SERVER_ERROR"));
    }

    @Test
    public void avatarFallbackRetriesOnlyForPremiumOrMarkupErrorsWhenPayloadExists() {
        assertTrue(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(400, "PREMIUM_ACCOUNT_REQUIRED"));
        assertTrue(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(400, "VIDEO_EMOJI_MARKUP_INVALID"));
        assertTrue(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(400, "STICKER_DOCUMENT_INVALID"));

        assertFalse(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(400, "PHOTO_CROP_SIZE_SMALL"));
        assertFalse(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(420, "FLOOD_WAIT_10"));
        assertFalse(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(-1, "PREMIUM_ACCOUNT_REQUIRED"));
        assertFalse(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(400, null));
        assertFalse(LocalPremiumClientRpc.shouldRetryAvatarWithoutEmojiMarkup(400, ""));

        assertTrue(LocalPremiumClientRpc.hasUploadedMediaPayload(
                0x01 | LocalPremiumClientRpc.FLAG_PROFILE_PHOTO_EMOJI_MARKUP,
                LocalPremiumClientRpc.FLAG_PROFILE_PHOTO_FILE_OR_VIDEO));
        assertTrue(LocalPremiumClientRpc.hasUploadedMediaPayload(
                0x02 | LocalPremiumClientRpc.FLAG_CHAT_PHOTO_EMOJI_MARKUP,
                LocalPremiumClientRpc.FLAG_CHAT_PHOTO_FILE_OR_VIDEO));
        assertFalse(LocalPremiumClientRpc.hasUploadedMediaPayload(
                LocalPremiumClientRpc.FLAG_PROFILE_PHOTO_EMOJI_MARKUP,
                LocalPremiumClientRpc.FLAG_PROFILE_PHOTO_FILE_OR_VIDEO));

        assertEquals(
                0x05,
                LocalPremiumClientRpc.stripMarkupFlag(
                        0x05 | LocalPremiumClientRpc.FLAG_PROFILE_PHOTO_EMOJI_MARKUP,
                        LocalPremiumClientRpc.FLAG_PROFILE_PHOTO_EMOJI_MARKUP));
        assertEquals(
                0x06,
                LocalPremiumClientRpc.stripMarkupFlag(
                        0x06 | LocalPremiumClientRpc.FLAG_CHAT_PHOTO_EMOJI_MARKUP,
                        LocalPremiumClientRpc.FLAG_CHAT_PHOTO_EMOJI_MARKUP));
    }
}
