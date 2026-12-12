package com.magiii.televipnext.settings.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.clients.ClientManager;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.utils.Utils;

import java.util.List;

/**
 * Pushes an in-sheet Supported Clients page displaying all supported official and third-party
 * Telegram clients alongside their verified max versions and an active indicator on the current host.
 */
final class SupportedClientsSheet {

    private SupportedClientsSheet() {}

    static void pushInto(
            Activity activity,
            UiBottomSheet sheet,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            Handler mainHandler,
            TextView toastView,
            Runnable[] hideToastHolder) {
        if (activity == null || sheet == null) return;
        try {
            LinearLayout page = sheet.pushPage(Translator.get(Keys.SupportedClientsTitle), null);
            if (page == null) return;

            String currentPkg = !TextUtils.isEmpty(Utils.pkgName) ? Utils.pkgName : activity.getPackageName();
            List<ClientManager.Client> officialClients = ClientManager.getSupportedClients(true);
            List<ClientManager.Client> thirdPartyClients = ClientManager.getSupportedClients(false);
            boolean rtl = Translator.isRtl();

            View officialCard = buildCategoryCard(
                    activity, p, mediumTf, boldTf, rtl,
                    Translator.get(Keys.SupportedClientsOfficial),
                    Color.rgb(42, 133, 255),
                    officialClients, currentPkg, mainHandler, toastView, hideToastHolder);
            page.addView(officialCard, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View thirdPartyCard = buildCategoryCard(
                    activity, p, mediumTf, boldTf, rtl,
                    Translator.get(Keys.SupportedClientsThirdParty),
                    Color.rgb(175, 82, 222),
                    thirdPartyClients, currentPkg, mainHandler, toastView, hideToastHolder);
            LinearLayout.LayoutParams tpLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tpLp.topMargin = UiSheetComponents.dp(activity, 12);
            page.addView(thirdPartyCard, tpLp);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static View buildCategoryCard(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            boolean rtl,
            String title,
            int badgeColor,
            List<ClientManager.Client> clients,
            String currentPkg,
            Handler mainHandler,
            TextView toastView,
            Runnable[] hideToastHolder) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiDesign.createCardDrawable(p, UiSheetComponents.dp(activity, p.cardRadiusDp)));
        card.setClipToOutline(true);

        LinearLayout headerRow = UiSheetComponents.createSectionHeaderRow(
                activity, p, mediumTf, title, badgeColor, UiDesign.ICON_DEVICES);
        TextView countPill = createPill(
                activity, mediumTf, String.valueOf(clients.size()), 12f,
                p.tokens.accentText, p.accentSoft, 0, 9, 3, 10);
        View spacer = new View(activity);
        if (rtl) {
            headerRow.addView(countPill, 0, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            headerRow.addView(spacer, 1, new LinearLayout.LayoutParams(0, 1, 1f));
        } else {
            headerRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
            headerRow.addView(countPill, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        card.addView(headerRow);

        for (ClientManager.Client client : clients) {
            card.addView(UiSheetComponents.createDivider(activity, p));
            card.addView(buildClientRow(activity, p, mediumTf, boldTf, rtl, client, currentPkg, mainHandler, toastView, hideToastHolder));
        }
        return card;
    }

    private static View buildClientRow(
            Activity activity,
            UiDesign.Palette p,
            Typeface mediumTf,
            Typeface boldTf,
            boolean rtl,
            ClientManager.Client client,
            String currentPkg,
            Handler mainHandler,
            TextView toastView,
            Runnable[] hideToastHolder) {
        String pkg = client.getPackageName();
        String name = client.getDisplayName();
        String variant = client.getVariantTag();
        boolean active = client.hasPackage(currentPkg);
        int avatarBg = CreditsItemRenderer.resolveAutoAvatarColor(pkg, p.accentBlue);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiSheetComponents.dp(activity, rtl ? 14 : 16), UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, rtl ? 16 : 14), UiSheetComponents.dp(activity, 11));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        TextView orb = new TextView(activity);
        orb.setText(CreditsItemRenderer.extractInitial(name, pkg));
        orb.setTextColor(CreditsItemRenderer.monogramTextColor(p, avatarBg));
        orb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        orb.setTypeface(boldTf);
        orb.setGravity(Gravity.CENTER);
        orb.setBackground(CreditsItemRenderer.createMonogramOrbDrawable(p, avatarBg));
        LinearLayout.LayoutParams orbLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 34), UiSheetComponents.dp(activity, 34));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);

        LinearLayout titleLine = new LinearLayout(activity);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        titleLine.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

        TextView nameTv = new TextView(activity);
        nameTv.setText(name);
        nameTv.setTextColor(p.textPrimary);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        nameTv.setTypeface(mediumTf);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);

        TextView varPill = !variant.isEmpty()
                ? createPill(activity, mediumTf, variant, 10.5f, p.textSecondary, p.nativeMutedPillBg, 0, 7, 1.5f, 7)
                : null;
        ImageView checkBadge = active
                ? createCheckCircleBadge(activity, p)
                : null;

        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nameTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        nameTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);

        if (rtl) {
            if (checkBadge != null) {
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 16));
                cLp.rightMargin = UiSheetComponents.dp(activity, 6);
                titleLine.addView(checkBadge, cLp);
            }
            if (varPill != null) {
                LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vLp.rightMargin = UiSheetComponents.dp(activity, 6);
                titleLine.addView(varPill, vLp);
            }
            titleLine.addView(nameTv, nameLp);
        } else {
            titleLine.addView(nameTv, nameLp);
            if (varPill != null) {
                LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                vLp.leftMargin = UiSheetComponents.dp(activity, 6);
                titleLine.addView(varPill, vLp);
            }
            if (checkBadge != null) {
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                        UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 16));
                cLp.leftMargin = UiSheetComponents.dp(activity, 6);
                titleLine.addView(checkBadge, cLp);
            }
        }
        textCol.addView(titleLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView pkgTv = new TextView(activity);
        pkgTv.setText(pkg);
        pkgTv.setTextColor(p.textSecondary);
        pkgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        pkgTv.setSingleLine(true);
        pkgTv.setEllipsize(TextUtils.TruncateAt.END);
        pkgTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        pkgTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        LinearLayout.LayoutParams pkgLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pkgLp.topMargin = UiSheetComponents.dp(activity, 2);
        textCol.addView(pkgTv, pkgLp);

        String maxVer = client.getMaxTestedVersion();
        boolean hasMax = !maxVer.isEmpty();
        String verLabel = hasMax
                ? Translator.get(Keys.SupportedClientsUpTo, maxVer)
                : Translator.get(Keys.SupportedClientsAuto);
        TextView verPill = createPill(
                activity, mediumTf, verLabel, 11.5f,
                hasMax ? p.tokens.accentText : p.textSecondary,
                hasMax ? p.accentSoft : p.nativeMutedPillBg,
                0, 9, 3.5f, 9);

        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (rtl) {
            verLp.rightMargin = UiSheetComponents.dp(activity, 8);
            orbLp.leftMargin = UiSheetComponents.dp(activity, 12);
            row.addView(verPill, verLp);
            row.addView(textCol, textLp);
            row.addView(orb, orbLp);
        } else {
            orbLp.rightMargin = UiSheetComponents.dp(activity, 12);
            textLp.rightMargin = UiSheetComponents.dp(activity, 8);
            row.addView(orb, orbLp);
            row.addView(textCol, textLp);
            row.addView(verPill, verLp);
        }

        row.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Client Package", pkg));
            }
            UiBottomSheet.showToast(toastView, mainHandler, hideToastHolder,
                    Translator.get(Keys.CopiedItem, pkg));
        });
        return row;
    }

    private static ImageView createCheckCircleBadge(Activity activity, UiDesign.Palette p) {
        ImageView iv = new ImageView(activity);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(p.accentBlue);
        iv.setBackground(bg);
        int pad = UiSheetComponents.dp(activity, 3);
        iv.setPadding(pad, pad, pad, pad);
        iv.setImageDrawable(UiDesign.UiIcons.checkIcon(p.tokens.onAccentText));
        return iv;
    }

    private static TextView createPill(
            Activity activity,
            Typeface tf,
            String text,
            float textSp,
            int textColor,
            int bgColor,
            int borderColor,
            float padHDp,
            float padVDp,
            float radiusDp) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        tv.setTypeface(tf);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(UiSheetComponents.dp(activity, padHDp), UiSheetComponents.dp(activity, padVDp),
                UiSheetComponents.dp(activity, padHDp), UiSheetComponents.dp(activity, padVDp));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(UiSheetComponents.dp(activity, radiusDp));
        if (borderColor != 0) {
            bg.setStroke(Math.max(1, UiSheetComponents.dp(activity, 0.75f)), borderColor);
        }
        tv.setBackground(bg);
        return tv;
    }
}
