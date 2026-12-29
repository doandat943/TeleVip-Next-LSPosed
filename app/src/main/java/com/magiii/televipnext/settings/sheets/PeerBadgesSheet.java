package com.magiii.televipnext.settings.sheets;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.magiii.televipnext.design.tokens.ContrastGuard;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Glyph;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Layer;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeKind.Scope;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeRenderer;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgeResolver;
import com.magiii.televipnext.features.ui.peerbadges.PeerBadgesConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.core.utils.Utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import com.magiii.televipnext.core.utils.AndroidHelpers;
import com.magiii.televipnext.design.uikit.UiBottomSheet;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.design.uikit.UiOptionSpec;
import com.magiii.televipnext.design.uikit.UiSheetComponents;
import com.magiii.televipnext.design.uikit.UiSheetScope;
import com.magiii.televipnext.design.uikit.UiSheetSpec;
import com.magiii.televipnext.design.components.UiVectorIcons;
/**
 * Bottom sheet for configuring Peer Badges across Relationship, Intrinsic, and Supplemental layers.
 */
public final class PeerBadgesSheet {

    private static final UiOptionSpec OPT_SURFACE_AVATAR =
            UiOptionSpec.of("SurfaceAvatar", Keys.PeerBadgesSurfaceAvatar);
    private static final UiOptionSpec OPT_SURFACE_PROFILE =
            UiOptionSpec.of("SurfaceProfile", Keys.PeerBadgesSurfaceProfile);
    private static final Map<PeerBadgeKind, UiOptionSpec> BADGE_OPTIONS;
    public static final UiSheetSpec SPEC;

    static {
        EnumMap<PeerBadgeKind, UiOptionSpec> map = new EnumMap<>(PeerBadgeKind.class);
        List<UiOptionSpec> allOptions = new ArrayList<>();
        allOptions.add(OPT_SURFACE_AVATAR);
        allOptions.add(OPT_SURFACE_PROFILE);
        for (PeerBadgeKind kind : PeerBadgeKind.values()) {
            String key = kind.settingsTitleKey;
            String id = key.startsWith("PeerBadge")
                    ? key.substring("PeerBadge".length())
                    : key;
            UiOptionSpec opt = UiOptionSpec.of(id, key);
            map.put(kind, opt);
            allOptions.add(opt);
        }
        BADGE_OPTIONS = Collections.unmodifiableMap(map);
        SPEC = UiSheetSpec
                .row(Keys.PeerBadges, UiSheetSpec.TAB_APPEARANCE, Keys.DisplayFormattingSettings)
                .keywords("account chat peer badges mutual contact admin owner bot forum channel avatar profile")
                .options(allOptions)
                .build();
    }

    private PeerBadgesSheet() {}

    public static void show(Context ctx, UiDesign.Palette p, Runnable onChanged) {
        Activity activity = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (activity == null || activity.isFinishing()) return;
        try {
            Typeface mediumTf = AndroidHelpers.mediumTypeface();
            boolean rtl = Translator.isRtl();
            UiBottomSheet sheet = UiBottomSheet.create(
                    activity, p, mediumTf, Translator.get(Keys.PeerBadges), 0.90f, 680);
            UiSheetScope ui = UiSheetScope.of(sheet, mediumTf);

            LinearLayout previewCard = ui.card();
            ui.sectionHeader(previewCard, Keys.PeerBadgesPreview,
                    0xFF2AABEE, UiVectorIcons.ICON_SPARKLES);

            LinearLayout previewBox = new LinearLayout(activity);
            previewBox.setOrientation(LinearLayout.VERTICAL);
            previewBox.setPadding(UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 12),
                    UiSheetComponents.dp(activity, 12), UiSheetComponents.dp(activity, 12));
            previewBox.setBackground(UiDesign.createInsetSurfaceDrawable(p, UiSheetComponents.dp(activity, 14)));

            HorizontalScrollView previewScroll = new HorizontalScrollView(activity);
            previewScroll.setHorizontalScrollBarEnabled(false);
            previewScroll.setFillViewport(true);
            LinearLayout pillRow = new LinearLayout(activity);
            pillRow.setOrientation(LinearLayout.HORIZONTAL);
            pillRow.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            pillRow.setGravity((rtl ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);

            final List<PreviewPillHolder> previewPills = new ArrayList<>();
            PeerBadgeKind[] sampleKinds = {
                    PeerBadgeKind.MUTUAL_CONTACT,
                    PeerBadgeKind.OWN_ROLE,
                    PeerBadgeKind.BOT,
                    PeerBadgeKind.CHAT_KIND,
                    PeerBadgeKind.PAID_MESSAGES,
                    PeerBadgeKind.NO_FORWARDS,
                    PeerBadgeKind.BLOCKED,
                    PeerBadgeKind.SHADOW_BANNED
            };
            for (int i = 0; i < sampleKinds.length; i++) {
                PeerBadgeKind k = sampleKinds[i];
                String sampleText = (k == PeerBadgeKind.PAID_MESSAGES)
                        ? PeerBadgeResolver.formatPaidMessagesLabel("25", Translator::get)
                        : Translator.get(k.shortLabelKey);
                PreviewPillHolder h = createPreviewPill(activity, mediumTf, rtl, k, sampleText);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.setMarginStart(UiSheetComponents.dp(activity, 6));
                pillRow.addView(h.root, lp);
                previewPills.add(h);
            }
            previewScroll.addView(pillRow);
            previewBox.addView(previewScroll);

            LinearLayout.LayoutParams pBoxLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pBoxLp.setMargins(UiSheetComponents.dp(activity, 14), 0, UiSheetComponents.dp(activity, 14), UiSheetComponents.dp(activity, 8));
            previewCard.addView(previewBox, pBoxLp);

            ui.hint(previewCard, Keys.PeerBadgesHint);

            LinearLayout surfacesCard = ui.card();
            ui.sectionHeader(surfacesCard, Keys.PeerBadgesSurfacesTitle,
                    0xFF0EA5E9, UiVectorIcons.ICON_UI);

            LinearLayout relationshipCard = ui.card();
            ui.sectionHeader(relationshipCard, Keys.PeerBadgesSectionRelationship,
                    0xFF2AABEE, UiVectorIcons.ICON_PREMIUM);

            LinearLayout intrinsicCard = ui.card();
            ui.sectionHeader(intrinsicCard, Keys.PeerBadgesSectionIntrinsic,
                    0xFF0891B2, UiVectorIcons.ICON_MESSAGES);

            LinearLayout supplementalCard = ui.card();
            ui.sectionHeader(supplementalCard, Keys.PeerBadgesSectionSupplemental,
                    0xFF7C4DFF, UiVectorIcons.ICON_SPARKLES);

            LinearLayout profileOnlyCard = ui.card();
            ui.sectionHeader(profileOnlyCard, Keys.PeerBadgesSectionProfileOnly,
                    0xFFF59E0B, UiVectorIcons.ICON_UI);

            final UiDesign.PillSwitchView[] masterSwRef = new UiDesign.PillSwitchView[1];
            final LinearLayout[][] pagesRef = new LinearLayout[1][];

            final java.util.function.Consumer<Boolean> syncUi = notify -> {
                PeerBadgesConfig.Config cfg = PeerBadgesConfig.load();
                boolean enabled = cfg.enabled;
                float activeAlpha = enabled ? 1.0f : 0.52f;
                if (pagesRef[0] != null) {
                    for (LinearLayout pg : pagesRef[0]) {
                        pg.setAlpha(activeAlpha);
                    }
                }

                for (PreviewPillHolder h : previewPills) {
                    boolean active = enabled && cfg.isBadgeEnabled(h.kind);
                    h.update(p, active, enabled);
                }
                if (notify && onChanged != null) onChanged.run();
            };
            Runnable refreshAll = () -> syncUi.accept(true);
            Runnable ensureMasterEnabled = () -> {
                if (!PeerBadgesConfig.isEnabled()) {
                    PeerBadgesConfig.setEnabled(true);
                    if (masterSwRef[0] != null) masterSwRef[0].setChecked(true, true);
                }
            };

            masterSwRef[0] = ui.master(
                    Keys.PeerBadges, null,
                    PeerBadgesConfig::isEnabled, PeerBadgesConfig::setEnabled, refreshAll);

            UiBottomSheet.TabController tc = ui.tabs(
                    Keys.PeerBadgesTabDisplay,
                    Keys.PeerBadgesTabTypes);
            pagesRef[0] = tc.pages;

            ui.toggle(surfacesCard, OPT_SURFACE_AVATAR,
                    () -> PeerBadgesConfig.isSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR),
                    v -> { if (v) ensureMasterEnabled.run(); PeerBadgesConfig.setSurfaceEnabled(PeerBadgesConfig.SURFACE_AVATAR, v); },
                    refreshAll);
            ui.toggle(surfacesCard, OPT_SURFACE_PROFILE,
                    () -> PeerBadgesConfig.isSurfaceEnabled(PeerBadgesConfig.SURFACE_PROFILE),
                    v -> { if (v) ensureMasterEnabled.run(); PeerBadgesConfig.setSurfaceEnabled(PeerBadgesConfig.SURFACE_PROFILE, v); },
                    refreshAll);

            for (PeerBadgeKind k : PeerBadgeKind.values()) {
                LinearLayout targetCard = k.isProfileOnly()
                        ? profileOnlyCard
                        : (k.layer == Layer.RELATIONSHIP
                                ? relationshipCard
                                : (k.layer == Layer.INTRINSIC ? intrinsicCard : supplementalCard));
                addBadgeToggleRow(ui, targetCard, BADGE_OPTIONS.get(k), k,
                        () -> PeerBadgesConfig.isBadgeEnabled(k),
                        v -> { if (v) ensureMasterEnabled.run(); PeerBadgesConfig.setBadgeEnabled(k, v); },
                        refreshAll, true);
            }

            tc.pages[0].addView(previewCard, UiSheetComponents.matchWrap());
            tc.pages[0].addView(surfacesCard, UiSheetComponents.topMarginLp(activity, 12));
            tc.pages[1].addView(relationshipCard, UiSheetComponents.matchWrap());
            tc.pages[1].addView(intrinsicCard, UiSheetComponents.topMarginLp(activity, 12));
            tc.pages[1].addView(supplementalCard, UiSheetComponents.topMarginLp(activity, 12));
            tc.pages[1].addView(profileOnlyCard, UiSheetComponents.topMarginLp(activity, 12));

            syncUi.accept(false);
            sheet.present(p.light);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static final class PreviewPillHolder {
        final PeerBadgeKind kind;
        final LinearLayout root;
        final GradientDrawable bg;
        final BadgeSwatchView icon;
        final TextView label;

        PreviewPillHolder(
                PeerBadgeKind kind,
                LinearLayout root,
                GradientDrawable bg,
                BadgeSwatchView icon,
                TextView label) {
            this.kind = kind;
            this.root = root;
            this.bg = bg;
            this.icon = icon;
            this.label = label;
        }

        void update(UiDesign.Palette p, boolean active, boolean masterEnabled) {
            if (active) {
                int onColor = ContrastGuard.bestOnColor(kind.color);
                bg.setColor(kind.color);
                label.setTextColor(onColor);
                icon.setGlyphColor(onColor);
                root.setAlpha(1.0f);
            } else {
                bg.setColor(p.pillFillTop);
                label.setTextColor(p.textSecondary);
                icon.setGlyphColor(p.textSecondary);
                root.setAlpha(masterEnabled ? 0.68f : 1.0f);
            }
        }
    }

    private static PreviewPillHolder createPreviewPill(
            Context ctx, Typeface mediumTf, boolean rtl, PeerBadgeKind kind, String text) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(UiSheetComponents.dp(ctx, 8), UiSheetComponents.dp(ctx, 4),
                UiSheetComponents.dp(ctx, 9), UiSheetComponents.dp(ctx, 4));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(UiSheetComponents.dp(ctx, 12));
        bg.setColor(kind.color);
        root.setBackground(bg);

        BadgeSwatchView icon = new BadgeSwatchView(ctx, kind.color, kind.glyph, false);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(ctx, 13), UiSheetComponents.dp(ctx, 13));
        iLp.setMarginEnd(UiSheetComponents.dp(ctx, 4));
        root.addView(icon, iLp);

        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(ContrastGuard.bestOnColor(kind.color));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(mediumTf);
        tv.setSingleLine(true);
        root.addView(tv);

        return new PreviewPillHolder(kind, root, bg, icon, tv);
    }

    private static UiDesign.PillSwitchView addBadgeToggleRow(
            UiSheetScope ui,
            LinearLayout card,
            UiOptionSpec opt,
            PeerBadgeKind swatchKind,
            UiSheetComponents.BoolGetter getter,
            UiSheetComponents.BoolSetter setter,
            Runnable onUpdate,
            boolean withDivider) {
        Activity activity = ui.activity;
        UiDesign.Palette p = ui.palette;
        boolean rtl = ui.rtl;
        if (withDivider) {
            card.addView(UiSheetComponents.createDivider(activity, p));
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 11),
                UiSheetComponents.dp(activity, 16), UiSheetComponents.dp(activity, 11));
        row.setMinimumHeight(UiSheetComponents.dp(activity, 50));
        row.setBackground(UiDesign.createRowRipple(p.ripple));

        if (swatchKind != null) {
            BadgeSwatchView swatch = new BadgeSwatchView(activity, swatchKind.color, swatchKind.glyph, true);
            LinearLayout.LayoutParams swIconLp = new LinearLayout.LayoutParams(
                    UiSheetComponents.dp(activity, 26), UiSheetComponents.dp(activity, 26));
            swIconLp.setMarginEnd(UiSheetComponents.dp(activity, 12));
            row.addView(swatch, swIconLp);
        }

        String subKey = null;
        if (swatchKind != null) {
            if (swatchKind.scope == Scope.GROUP_CHAT_ONLY) {
                subKey = Keys.PeerBadgesScopeGroupContext;
            } else if (swatchKind == PeerBadgeKind.PRIVATE_RESTRICTIONS) {
                subKey = Keys.PeerBadgePrivateRestrictionsDesc;
            } else if (swatchKind == PeerBadgeKind.BOT_PROPERTIES) {
                subKey = Keys.PeerBadgeBotPropertiesDesc;
            }
        }

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.setMarginEnd(UiSheetComponents.dp(activity, 12));

        TextView titleTv = new TextView(activity);
        titleTv.setText(Translator.get(opt.titleKey));
        titleTv.setTextColor(p.textPrimary);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        titleTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
        titleTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        textCol.addView(titleTv);

        if (subKey != null) {
            TextView subTv = new TextView(activity);
            subTv.setText(Translator.get(subKey));
            subTv.setTextColor(p.textSecondary);
            subTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            subTv.setGravity(rtl ? Gravity.RIGHT : Gravity.LEFT);
            subTv.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = UiSheetComponents.dp(activity, 1);
            textCol.addView(subTv, subLp);
        }
        row.addView(textCol, textLp);

        UiDesign.PillSwitchView sw = new UiDesign.PillSwitchView(activity, getter.get(), p);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                UiSheetComponents.dp(activity, 48), UiSheetComponents.dp(activity, 28));
        row.addView(sw, swLp);

        Runnable toggle = () -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            sw.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            setter.set(next);
            onUpdate.run();
        };
        row.setOnClickListener(v -> toggle.run());
        sw.setOnClickListener(v -> toggle.run());
        card.addView(row);
        ui.bind(row, opt);
        return sw;
    }

    /** Crisp circular or bare vector icon view using {@link PeerBadges#drawBadgeGlyph}. */
    private static final class BadgeSwatchView extends View {
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Glyph glyph;
        private final boolean drawCircle;
        private int glyphColor;

        BadgeSwatchView(Context ctx, int circleColor, Glyph glyph, boolean drawCircle) {
            super(ctx);
            this.glyph = glyph;
            this.drawCircle = drawCircle;
            this.glyphColor = ContrastGuard.bestOnColor(circleColor);
            this.bgPaint.setStyle(Paint.Style.FILL);
            this.bgPaint.setColor(circleColor);
        }

        void setGlyphColor(int color) {
            this.glyphColor = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            if (w <= 0f || h <= 0f) return;
            float cx = w * 0.5f;
            float cy = h * 0.5f;
            float r = Math.min(w, h) * 0.5f;
            float density = getResources().getDisplayMetrics().density;
            if (drawCircle) {
                canvas.drawCircle(cx, cy, r, bgPaint);
                PeerBadgeRenderer.drawBadgeGlyph(canvas, glyph, cx, cy, r * 0.52f, 1.45f * density, glyphColor, 255);
            } else {
                PeerBadgeRenderer.drawBadgeGlyph(canvas, glyph, cx, cy, r * 0.80f, 1.3f * density, glyphColor, 255);
            }
        }
    }
}
