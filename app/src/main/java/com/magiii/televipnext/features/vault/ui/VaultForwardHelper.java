package com.magiii.televipnext.features.vault.ui;

import android.app.Activity;
import android.graphics.Typeface;

import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiChatPickerPage;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.features.messages.forward.ForwardAsCopyHelper;
import com.magiii.televipnext.features.vault.VaultMediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-sheet Telegram forward flow for Vault entries (Deleted, Edited, Secret), using
 * {@link UiChatPickerPage#openForForward} with Saved Messages pinned first and sending via native
 * {@link ForwardAsCopyHelper#sendLocalContentToPeer}.
 */
public final class VaultForwardHelper {

    private VaultForwardHelper() {}

    public static void openForwardPicker(
            final Activity activity,
            final UiBottomSheet sheet,
            final UiDesign.Palette p,
            final Typeface mediumTf,
            final boolean rtl,
            final int account,
            final String mediaPath,
            final String text,
            final String mediaSummary,
            final AtomicBoolean dismissed) {
        if (activity == null || activity.isFinishing() || sheet == null || p == null) return;
        final boolean hasMedia = VaultMediaStore.hasSavedFile(mediaPath);
        final String cleanText = text != null ? text.trim() : "";
        if (!hasMedia && cleanText.isEmpty()) return;

        final File mediaFile = hasMedia ? new File(mediaPath) : null;
        final Map<Long, String> chosen = new LinkedHashMap<>();
        String title = Translator.get(Keys.VaultForwardAction);
        UiChatPickerPage.openForForward(
                activity, sheet, p, mediumTf, rtl, account, title, title,
                UiChatPickerPage.forMap(chosen), () -> {
                    if (chosen.isEmpty()) return;
                    final List<Long> targets = new ArrayList<>(chosen.keySet());
                    chosen.clear();

                    Runnable dispatch = () -> {
                        int sent = 0;
                        for (Long targetPeer : targets) {
                            if (targetPeer != null && targetPeer != 0L
                                    && ForwardAsCopyHelper.sendLocalContentToPeer(
                                            account, targetPeer, mediaFile, cleanText, mediaSummary, true)) {
                                sent++;
                            }
                        }
                        if (!activity.isFinishing() && (dismissed == null || !dismissed.get())) {
                            sheet.showToast(Translator.get(
                                    sent > 0 ? Keys.MsgMenuForwardedToast : Keys.MsgMenuActionFailed));
                        }
                    };

                    if (hasMedia && mediaFile != null) {
                        ModuleStorage.getStorage().post(() -> {
                            ForwardAsCopyHelper.prewarmLocalMediaThumbnailIfNeeded(mediaFile, mediaSummary);
                            MainThread.post(dispatch);
                        });
                    } else {
                        dispatch.run();
                    }
                });
    }
}
