package com.magiii.televipnext.design.components;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;

import com.magiii.televipnext.design.atmosphere.AtmosphereArtwork;
import com.magiii.televipnext.design.atmosphere.AtmosphereEngine;
import com.magiii.televipnext.design.atmosphere.AtmospherePack;
import com.magiii.televipnext.design.custom.CustomThemeCodec;
import com.magiii.televipnext.design.custom.DesignConfig;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.tokens.ContrastGuard;

/**
 * Self-contained programmatic vector icons drawn on a 24x24 Canvas grid so they work inside any
 * hooked Telegram client Context without relying on module {@code R.drawable} resources.
 */
public final class UiVectorIcons {

    public static final int ICON_GHOST = 1;
    public static final int ICON_MESSAGES = 2;
    public static final int ICON_MEDIA = 3;
    public static final int ICON_CONNECTIONS = 4;
    public static final int ICON_UI = 5;
    public static final int ICON_STORIES = 6;
    public static final int ICON_SPARKLES = 7;
    public static final int ICON_TELEGRAM = 8;
    public static final int ICON_RESTART = 9;
    public static final int ICON_CODE = 10;
    public static final int ICON_UPDATE = 11;
    public static final int ICON_LANGUAGE = 12;
    public static final int ICON_GLASS = 13;
    public static final int ICON_EXPERIMENTAL = 14;
    public static final int ICON_PREMIUM = 15;
    public static final int ICON_DEVICES = 16;
    public static final int ICON_BUG = 17;
    public static final int ICON_VAULT = 18;
    public static final int ICON_BACKUP = 19;
    public static final int ICON_PALETTE = 20;

    private UiVectorIcons() {}

    public static Drawable backArrow(int color) {
        return new VectorDrawable24(color, true, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.1f);
                c.drawLine(19f, 12f, 5f, 12f, stroke);
                Path p = new Path();
                p.moveTo(11.5f, 5.5f);
                p.lineTo(5f, 12f);
                p.lineTo(11.5f, 18.5f);
                c.drawPath(p, stroke);
            }
        };
    }

    public static Drawable moonIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                Path p = new Path();
                p.moveTo(20.2f, 14.8f);
                p.cubicTo(19.0f, 15.2f, 17.7f, 15.4f, 16.4f, 15.4f);
                p.cubicTo(11.5f, 15.4f, 7.6f, 11.5f, 7.6f, 6.6f);
                p.cubicTo(7.6f, 5.3f, 7.9f, 4.1f, 8.3f, 3.0f);
                p.cubicTo(5.0f, 4.2f, 2.7f, 7.4f, 2.7f, 11.2f);
                p.cubicTo(2.7f, 16.0f, 6.6f, 19.9f, 11.4f, 19.9f);
                p.cubicTo(15.3f, 19.9f, 18.6f, 17.7f, 20.2f, 14.8f);
                p.close();
                c.drawPath(p, fill);
            }
        };
    }

    public static Drawable sunIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                c.drawCircle(12f, 12f, 4.2f, fill);
                float[][] rays = {
                        {12f, 2.6f, 12f, 5.0f},
                        {12f, 19.0f, 12f, 21.4f},
                        {2.6f, 12f, 5.0f, 12f},
                        {19.0f, 12f, 21.4f, 12f},
                        {5.35f, 5.35f, 7.05f, 7.05f},
                        {16.95f, 16.95f, 18.65f, 18.65f},
                        {18.65f, 5.35f, 16.95f, 7.05f},
                        {7.05f, 16.95f, 5.35f, 18.65f}
                };
                for (float[] r : rays) {
                    c.drawLine(r[0], r[1], r[2], r[3], stroke);
                }
            }
        };
    }

    public static Drawable restartIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.1f);
                RectF arc = new RectF(4.8f, 4.8f, 19.2f, 19.2f);
                c.drawArc(arc, -45f, 290f, false, stroke);
                Path arrow = new Path();
                arrow.moveTo(15.2f, 3.6f);
                arrow.lineTo(19.8f, 4.6f);
                arrow.lineTo(17.8f, 9.0f);
                arrow.close();
                c.drawPath(arrow, fill);
            }
        };
    }

    public static Drawable closeIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                c.drawLine(6.2f, 6.2f, 17.8f, 17.8f, stroke);
                c.drawLine(17.8f, 6.2f, 6.2f, 17.8f, stroke);
            }
        };
    }

    public static Drawable checkIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.3f);
                Path p = new Path();
                p.moveTo(5.2f, 12.6f);
                p.lineTo(9.8f, 17.2f);
                p.lineTo(18.8f, 7.6f);
                c.drawPath(p, stroke);
            }
        };
    }

    public static Drawable slidersIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                c.drawLine(4.5f, 6.5f, 19.5f, 6.5f, stroke);
                c.drawCircle(9.0f, 6.5f, 2.2f, fill);

                c.drawLine(4.5f, 12.0f, 19.5f, 12.0f, stroke);
                c.drawCircle(15.2f, 12.0f, 2.2f, fill);

                c.drawLine(4.5f, 17.5f, 19.5f, 17.5f, stroke);
                c.drawCircle(9.8f, 17.5f, 2.2f, fill);
            }
        };
    }

    public static Drawable chevronRight(int color) {
        return chevronRight(color, false);
    }

    public static Drawable chevronRight(int color, boolean rtl) {
        return new VectorDrawable24(color, true, rtl) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                Path p = new Path();
                p.moveTo(9.2f, 6.0f);
                p.lineTo(15.2f, 12.0f);
                p.lineTo(9.2f, 18.0f);
                c.drawPath(p, stroke);
            }
        };
    }

    /** Crisp 2x2 rounded-square outline grid indicating a multi-tool TeleVip hub entry. */
    public static Drawable hubGridIcon(int color, int sizePx) {
        return new VectorDrawable24(color, false, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                float r = 1.8f;
                c.drawRoundRect(new RectF(3.8f, 3.8f, 10.2f, 10.2f), r, r, stroke);
                c.drawRoundRect(new RectF(13.8f, 3.8f, 20.2f, 10.2f), r, r, stroke);
                c.drawRoundRect(new RectF(3.8f, 13.8f, 10.2f, 20.2f), r, r, stroke);
                c.drawRoundRect(new RectF(13.8f, 13.8f, 20.2f, 20.2f), r, r, stroke);
            }

            @Override
            public int getIntrinsicWidth() {
                return sizePx;
            }

            @Override
            public int getIntrinsicHeight() {
                return sizePx;
            }
        };
    }

    /** Right-pointing chevron for ActionBarMenuSubItem (Telegram mirrors rightIcon in RTL via scaleX). */
    public static Drawable menuChevronRight(int color, int sizePx) {
        return new VectorDrawable24(color, false, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                Path p = new Path();
                p.moveTo(9.5f, 6.5f);
                p.lineTo(15.0f, 12.0f);
                p.lineTo(9.5f, 17.5f);
                c.drawPath(p, stroke);
            }

            @Override
            public int getIntrinsicWidth() {
                return sizePx;
            }

            @Override
            public int getIntrinsicHeight() {
                return sizePx;
            }
        };
    }

    public static Drawable chevronDown(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                Path p = new Path();
                p.moveTo(6.0f, 9.2f);
                p.lineTo(12.0f, 15.2f);
                p.lineTo(18.0f, 9.2f);
                c.drawPath(p, stroke);
            }
        };
    }

    public static Drawable chevronUp(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                Path p = new Path();
                p.moveTo(6.0f, 14.8f);
                p.lineTo(12.0f, 8.8f);
                p.lineTo(18.0f, 14.8f);
                c.drawPath(p, stroke);
            }
        };
    }

    public static Drawable pinIcon(int color, boolean filled) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                c.save();
                c.rotate(45f, 12f, 12f);
                Path body = new Path();
                body.moveTo(8.6f, 4.8f);
                body.lineTo(15.4f, 4.8f);
                body.lineTo(14.3f, 6.2f);
                body.lineTo(14.0f, 10.4f);
                body.lineTo(16.5f, 13.4f);
                body.lineTo(7.5f, 13.4f);
                body.lineTo(10.0f, 10.4f);
                body.lineTo(9.7f, 6.2f);
                body.close();
                if (filled) {
                    c.drawPath(body, fill);
                    stroke.setStrokeWidth(1.6f);
                    c.drawPath(body, stroke);
                } else {
                    stroke.setStrokeWidth(1.85f);
                    c.drawPath(body, stroke);
                }
                stroke.setStrokeWidth(2.0f);
                c.drawLine(12.0f, 13.4f, 12.0f, 20.2f, stroke);
                c.restore();
            }
        };
    }

    public static Drawable eyeOffIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                Path eye = new Path();
                eye.moveTo(3.0f, 12.0f);
                eye.quadTo(12.0f, 5.4f, 21.0f, 12.0f);
                eye.quadTo(12.0f, 18.6f, 3.0f, 12.0f);
                eye.close();
                c.drawPath(eye, stroke);
                c.drawCircle(12.0f, 12.0f, 2.3f, stroke);
                c.drawLine(4.5f, 4.5f, 19.5f, 19.5f, stroke);
            }
        };
    }

    public static Drawable plusIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                c.drawLine(12.0f, 5.5f, 12.0f, 18.5f, stroke);
                c.drawLine(5.5f, 12.0f, 18.5f, 12.0f, stroke);
            }
        };
    }

    public static Drawable infoIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                c.drawCircle(12f, 12f, 8.6f, stroke);
                c.drawCircle(12f, 8.1f, 1.15f, fill);
                c.drawLine(12f, 11.4f, 12f, 16.4f, stroke);
            }
        };
    }

    public static Drawable searchIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.15f);
                c.drawCircle(10.6f, 10.6f, 6.2f, stroke);
                c.drawLine(15.1f, 15.1f, 19.6f, 19.6f, stroke);
            }
        };
    }

    public static Drawable translateIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                c.drawLine(8.1f, 3.6f, 8.1f, 5.8f, stroke);
                c.drawLine(3.4f, 5.8f, 12.8f, 5.8f, stroke);
                Path rightSweep = new Path();
                rightSweep.moveTo(10.9f, 5.8f);
                rightSweep.quadTo(9.4f, 10.6f, 4.2f, 13.6f);
                c.drawPath(rightSweep, stroke);
                Path leftSweep = new Path();
                leftSweep.moveTo(5.8f, 7.9f);
                leftSweep.quadTo(8.2f, 10.9f, 11.5f, 13.2f);
                c.drawPath(leftSweep, stroke);

                Path letterA = new Path();
                letterA.moveTo(12.8f, 20.2f);
                letterA.lineTo(16.7f, 10.4f);
                letterA.lineTo(20.6f, 20.2f);
                c.drawPath(letterA, stroke);
                c.drawLine(14.2f, 17.0f, 19.2f, 17.0f, stroke);
            }
        };
    }

    public static Drawable openInClientIcon(int color, boolean rtl) {
        return new VectorDrawable24(color, true, rtl) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.1f);
                Path box = new Path();
                box.moveTo(10.5f, 5.5f);
                box.lineTo(6.4f, 5.5f);
                box.quadTo(4.5f, 5.5f, 4.5f, 7.4f);
                box.lineTo(4.5f, 17.6f);
                box.quadTo(4.5f, 19.5f, 6.4f, 19.5f);
                box.lineTo(16.6f, 19.5f);
                box.quadTo(18.5f, 19.5f, 18.5f, 17.6f);
                box.lineTo(18.5f, 13.5f);
                c.drawPath(box, stroke);

                c.drawLine(11.2f, 12.8f, 19.2f, 4.8f, stroke);
                Path arrow = new Path();
                arrow.moveTo(14.0f, 4.8f);
                arrow.lineTo(19.2f, 4.8f);
                arrow.lineTo(19.2f, 10.0f);
                c.drawPath(arrow, stroke);
            }
        };
    }

    public static Drawable brandEmblemDrawable(SurfaceMaterial material, int cornerRadiusPx) {
        SurfaceMaterial m = material != null ? material : SurfaceMaterial.CLEAN;
        final AtmospherePack pack = AtmosphereEngine.resolveActivePack();
        final boolean hasCustomBadge = pack.isActive() && !pack.customBadgeBase64.isEmpty();
        if (hasCustomBadge) {
            final Bitmap bmp = CustomThemeCodec.decodeBase64Bitmap(pack.customBadgeBase64);
            if (bmp != null) {
                return new Drawable() {
                    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    private final Path clip = new Path();
                    private final RectF rect = new RectF();
                    @Override
                    public void draw(Canvas canvas) {
                        Rect b = getBounds();
                        if (b.isEmpty() || bmp.isRecycled()) return;
                        rect.set(b);
                        clip.reset();
                        clip.addRoundRect(rect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW);
                        canvas.save();
                        canvas.clipPath(clip);
                        canvas.drawBitmap(bmp, null, rect, paint);
                        canvas.restore();
                    }
                    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
                    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
                    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
                };
            }
        }

        final boolean hasAccessory = pack.isActive()
                && pack.emblemHatStyle != AtmospherePack.EmblemHatStyle.NONE;
        final GradientDrawable bg;
        final int eyeColor;
        if (pack.isActive()) {
            bg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{pack.accentLight, pack.secondaryLight});
            eyeColor = ContrastGuard.blend(pack.accentLight, pack.secondaryLight, 0.45f);
        } else if (m == SurfaceMaterial.LIQUID_GLASS) {
            bg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.rgb(56, 189, 248), Color.rgb(0, 122, 255)});
            eyeColor = Color.rgb(24, 150, 252);
        } else if (m == SurfaceMaterial.NEON_AURORA) {
            bg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.rgb(139, 92, 246), Color.rgb(236, 72, 153)});
            eyeColor = Color.rgb(184, 82, 200);
        } else {
            int brandBlue = Color.rgb(0, 122, 255);
            bg = new GradientDrawable();
            bg.setColor(brandBlue);
            eyeColor = brandBlue;
        }
        bg.setCornerRadius(cornerRadiusPx);

        Drawable fg = new VectorDrawable24(Color.WHITE, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                Path ghost = new Path();
                ghost.moveTo(5.6f, 19.6f);
                ghost.lineTo(5.6f, 10.6f);
                ghost.cubicTo(5.6f, 5.9f, 8.6f, 3.6f, 12.0f, 3.6f);
                ghost.cubicTo(15.4f, 3.6f, 18.4f, 5.9f, 18.4f, 10.6f);
                ghost.lineTo(18.4f, 19.6f);
                ghost.cubicTo(17.1f, 18.2f, 15.8f, 18.2f, 14.8f, 19.6f);
                ghost.cubicTo(13.8f, 18.2f, 12.8f, 18.2f, 12.0f, 19.6f);
                ghost.cubicTo(11.2f, 18.2f, 10.2f, 18.2f, 9.2f, 19.6f);
                ghost.cubicTo(8.2f, 18.2f, 6.9f, 18.2f, 5.6f, 19.6f);
                ghost.close();

                Paint eyeCut = new Paint(Paint.ANTI_ALIAS_FLAG);
                eyeCut.setColor(eyeColor);
                eyeCut.setStyle(Paint.Style.FILL);

                if (hasAccessory) {
                    c.save();
                    c.translate(12f, 20.8f);
                    c.scale(0.84f, 0.84f);
                    c.translate(-12f, -20.8f);
                    c.drawPath(ghost, fill);
                    c.drawCircle(9.8f, 10.8f, 1.35f, eyeCut);
                    c.drawCircle(14.2f, 10.8f, 1.35f, eyeCut);
                    c.restore();

                    AtmosphereArtwork.drawEmblemAccessory(c, pack.emblemHatStyle, 12.0f, 7.6f, 0.92f);
                } else {
                    c.drawPath(ghost, fill);
                    c.drawCircle(9.8f, 10.8f, 1.35f, eyeCut);
                    c.drawCircle(14.2f, 10.8f, 1.35f, eyeCut);
                }
            }
        };

        LayerDrawable layer = new LayerDrawable(new Drawable[]{bg, fg});
        int inset = Math.max(2, Math.round(cornerRadiusPx * (hasAccessory ? 0.30f : 0.42f)));
        layer.setLayerInset(1, inset, inset, inset, inset);
        return layer;
    }

    public static Drawable badgeDrawable(int bgColor, int cornerRadiusPx, int iconType, int fgColor) {
        SurfaceMaterial m = DesignConfig.getCurrentMaterial();
        boolean solid = (m == SurfaceMaterial.LIQUID_GLASS || m == SurfaceMaterial.NEON_AURORA);
        return badgeDrawable(solid, bgColor, cornerRadiusPx, iconType, fgColor);
    }

    public static Drawable badgeDrawable(boolean solid, int bgColor, int cornerRadiusPx, int iconType, int fgColor) {
        final GradientDrawable bg;
        if (solid) {
            int topColor = lightenColor(bgColor, 0.22f);
            bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{topColor, bgColor});
        } else {
            bg = new GradientDrawable();
            bg.setColor(Color.argb(28, Color.red(bgColor), Color.green(bgColor), Color.blue(bgColor)));
        }
        bg.setCornerRadius(cornerRadiusPx);

        int iconColor = solid ? fgColor : bgColor;
        Drawable fg = iconDrawable(iconType, iconColor);

        LayerDrawable layer = new LayerDrawable(new Drawable[]{bg, fg});
        int inset = Math.max(2, Math.round(cornerRadiusPx * 0.55f));
        layer.setLayerInset(1, inset, inset, inset, inset);
        return layer;
    }

    public static Drawable iconDrawable(int iconType, int iconColor) {
        return new VectorDrawable24(iconColor, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                switch (iconType) {
                    case ICON_GHOST: {
                        Path eye = new Path();
                        eye.moveTo(2.5f, 12f);
                        eye.quadTo(12f, 4.5f, 21.5f, 12f);
                        eye.quadTo(12f, 19.5f, 2.5f, 12f);
                        c.drawPath(eye, stroke);
                        c.drawCircle(12f, 12f, 2.6f, fill);
                        c.drawLine(4.5f, 4.5f, 19.5f, 19.5f, stroke);
                        break;
                    }
                    case ICON_MESSAGES: {
                        Path bubble = new Path();
                        bubble.moveTo(4f, 6.5f);
                        bubble.quadTo(4f, 4.5f, 6f, 4.5f);
                        bubble.lineTo(18f, 4.5f);
                        bubble.quadTo(20f, 4.5f, 20f, 6.5f);
                        bubble.lineTo(20f, 15.0f);
                        bubble.quadTo(20f, 17.0f, 18f, 17.0f);
                        bubble.lineTo(9.2f, 17.0f);
                        bubble.lineTo(5.2f, 20.3f);
                        bubble.lineTo(5.8f, 17.0f);
                        bubble.quadTo(4f, 17.0f, 4f, 15.0f);
                        bubble.close();
                        c.drawPath(bubble, stroke);
                        c.drawLine(8.2f, 9.2f, 15.8f, 9.2f, stroke);
                        c.drawLine(8.2f, 12.6f, 13.4f, 12.6f, stroke);
                        break;
                    }
                    case ICON_MEDIA: {
                        RectF frame = new RectF(4f, 5f, 20f, 19f);
                        c.drawRoundRect(frame, 2.5f, 2.5f, stroke);
                        c.drawCircle(8.5f, 9.3f, 1.4f, fill);
                        Path mtn = new Path();
                        mtn.moveTo(6f, 17f);
                        mtn.lineTo(10.5f, 12f);
                        mtn.lineTo(13.5f, 15f);
                        mtn.lineTo(16f, 12.5f);
                        mtn.lineTo(18.5f, 17f);
                        mtn.close();
                        c.drawPath(mtn, fill);
                        break;
                    }
                    case ICON_CONNECTIONS: {
                        Path bolt = new Path();
                        bolt.moveTo(13.5f, 3.2f);
                        bolt.lineTo(6.2f, 13.0f);
                        bolt.lineTo(11.6f, 13.0f);
                        bolt.lineTo(10.2f, 20.8f);
                        bolt.lineTo(17.8f, 10.6f);
                        bolt.lineTo(12.3f, 10.6f);
                        bolt.close();
                        c.drawPath(bolt, fill);
                        break;
                    }
                    case ICON_UI: {
                        Path pal = new Path();
                        pal.addCircle(12f, 12f, 7.6f, Path.Direction.CW);
                        c.drawPath(pal, stroke);
                        c.drawCircle(9.2f, 9.5f, 1.3f, fill);
                        c.drawCircle(14.2f, 8.8f, 1.3f, fill);
                        c.drawCircle(15.6f, 13.2f, 1.3f, fill);
                        c.drawCircle(10.4f, 15.0f, 1.6f, fill);
                        break;
                    }
                    case ICON_STORIES: {
                        c.drawCircle(12f, 12f, 7.6f, stroke);
                        Path play = new Path();
                        play.moveTo(10.2f, 8.5f);
                        play.lineTo(16.2f, 12f);
                        play.lineTo(10.2f, 15.5f);
                        play.close();
                        c.drawPath(play, fill);
                        break;
                    }
                    case ICON_SPARKLES: {
                        Path s1 = new Path();
                        s1.moveTo(10.5f, 4.0f);
                        s1.quadTo(10.8f, 10.2f, 17.0f, 10.5f);
                        s1.quadTo(10.8f, 10.8f, 10.5f, 17.0f);
                        s1.quadTo(10.2f, 10.8f, 4.0f, 10.5f);
                        s1.quadTo(10.2f, 10.2f, 10.5f, 4.0f);
                        s1.close();
                        c.drawPath(s1, fill);

                        Path s2 = new Path();
                        s2.moveTo(17.5f, 13.5f);
                        s2.quadTo(17.7f, 16.3f, 20.5f, 16.5f);
                        s2.quadTo(17.7f, 16.7f, 17.5f, 19.5f);
                        s2.quadTo(17.3f, 16.7f, 14.5f, 16.5f);
                        s2.quadTo(17.3f, 16.3f, 17.5f, 13.5f);
                        s2.close();
                        c.drawPath(s2, fill);
                        break;
                    }
                    case ICON_TELEGRAM: {
                        Path plane = new Path();
                        plane.moveTo(20.0f, 4.6f);
                        plane.lineTo(3.5f, 11.4f);
                        plane.lineTo(9.4f, 13.7f);
                        plane.lineTo(17.2f, 7.6f);
                        plane.lineTo(11.3f, 14.9f);
                        plane.lineTo(16.8f, 19.4f);
                        plane.close();
                        c.drawPath(plane, fill);
                        break;
                    }
                    case ICON_CODE: {
                        stroke.setStrokeWidth(2.0f);
                        Path left = new Path();
                        left.moveTo(8.5f, 7.5f);
                        left.lineTo(4.2f, 12.0f);
                        left.lineTo(8.5f, 16.5f);
                        c.drawPath(left, stroke);

                        Path right = new Path();
                        right.moveTo(15.5f, 7.5f);
                        right.lineTo(19.8f, 12.0f);
                        right.lineTo(15.5f, 16.5f);
                        c.drawPath(right, stroke);

                        c.drawLine(13.4f, 6.0f, 10.6f, 18.0f, stroke);
                        break;
                    }
                    case ICON_UPDATE: {
                        stroke.setStrokeWidth(2.1f);
                        c.drawLine(12.0f, 4.2f, 12.0f, 14.5f, stroke);
                        Path chevron = new Path();
                        chevron.moveTo(7.8f, 10.8f);
                        chevron.lineTo(12.0f, 15.0f);
                        chevron.lineTo(16.2f, 10.8f);
                        c.drawPath(chevron, stroke);

                        Path tray = new Path();
                        tray.moveTo(5.2f, 15.5f);
                        tray.lineTo(5.2f, 18.2f);
                        tray.quadTo(5.2f, 19.5f, 6.5f, 19.5f);
                        tray.lineTo(17.5f, 19.5f);
                        tray.quadTo(18.8f, 19.5f, 18.8f, 18.2f);
                        tray.lineTo(18.8f, 15.5f);
                        c.drawPath(tray, stroke);
                        break;
                    }
                    case ICON_LANGUAGE: {
                        stroke.setStrokeWidth(1.9f);
                        c.drawCircle(12f, 12f, 7.6f, stroke);
                        RectF meridian = new RectF(8.6f, 4.4f, 15.4f, 19.6f);
                        c.drawOval(meridian, stroke);
                        c.drawLine(4.4f, 12f, 19.6f, 12f, stroke);
                        c.drawLine(5.8f, 8.2f, 18.2f, 8.2f, stroke);
                        c.drawLine(5.8f, 15.8f, 18.2f, 15.8f, stroke);
                        break;
                    }
                    case ICON_GLASS: {
                        stroke.setStrokeWidth(1.9f);
                        Path drop = new Path();
                        drop.moveTo(12.0f, 3.6f);
                        drop.cubicTo(15.6f, 8.2f, 18.2f, 11.4f, 18.2f, 14.5f);
                        drop.cubicTo(18.2f, 18.0f, 15.4f, 20.6f, 12.0f, 20.6f);
                        drop.cubicTo(8.6f, 20.6f, 5.8f, 18.0f, 5.8f, 14.5f);
                        drop.cubicTo(5.8f, 11.4f, 8.4f, 8.2f, 12.0f, 3.6f);
                        drop.close();
                        c.drawPath(drop, stroke);
                        Path shine = new Path();
                        shine.moveTo(9.2f, 14.4f);
                        shine.quadTo(9.4f, 17.0f, 11.8f, 17.6f);
                        c.drawPath(shine, stroke);
                        break;
                    }
                    case ICON_EXPERIMENTAL: {
                        stroke.setStrokeWidth(1.85f);
                        Path flask = new Path();
                        flask.moveTo(9.4f, 4.2f);
                        flask.lineTo(14.6f, 4.2f);
                        flask.moveTo(10.3f, 4.2f);
                        flask.lineTo(10.3f, 9.2f);
                        flask.lineTo(5.6f, 17.6f);
                        flask.quadTo(4.9f, 19.4f, 6.8f, 19.6f);
                        flask.lineTo(17.2f, 19.6f);
                        flask.quadTo(19.1f, 19.4f, 18.4f, 17.6f);
                        flask.lineTo(13.7f, 9.2f);
                        flask.lineTo(13.7f, 4.2f);
                        c.drawPath(flask, stroke);
                        c.drawLine(7.6f, 15.0f, 16.4f, 15.0f, stroke);
                        c.drawCircle(10.2f, 17.3f, 0.9f, fill);
                        c.drawCircle(13.5f, 16.9f, 0.7f, fill);
                        break;
                    }
                    case ICON_PREMIUM: {
                        Path star = new Path();
                        star.moveTo(12.0f, 5.0f);
                        star.lineTo(13.88f, 9.61f);
                        star.lineTo(18.85f, 9.98f);
                        star.lineTo(15.04f, 13.19f);
                        star.lineTo(16.23f, 18.02f);
                        star.lineTo(12.0f, 15.4f);
                        star.lineTo(7.77f, 18.02f);
                        star.lineTo(8.96f, 13.19f);
                        star.lineTo(5.15f, 9.98f);
                        star.lineTo(10.12f, 9.61f);
                        star.close();
                        c.drawPath(star, fill);
                        break;
                    }
                    case ICON_DEVICES: {
                        stroke.setStrokeWidth(1.9f);
                        RectF phone = new RectF(7.2f, 3.8f, 16.8f, 20.2f);
                        c.drawRoundRect(phone, 2.2f, 2.2f, stroke);
                        c.drawLine(10.5f, 6.2f, 13.5f, 6.2f, stroke);
                        c.drawLine(10.2f, 17.8f, 13.8f, 17.8f, stroke);
                        break;
                    }
                    case ICON_BUG: {
                        stroke.setStrokeWidth(1.85f);
                        RectF head = new RectF(9.0f, 5.2f, 15.0f, 10.6f);
                        c.drawArc(head, 180f, 180f, false, stroke);
                        c.drawLine(10.2f, 5.6f, 8.6f, 3.6f, stroke);
                        c.drawLine(13.8f, 5.6f, 15.4f, 3.6f, stroke);
                        RectF body = new RectF(7.4f, 8.2f, 16.6f, 19.6f);
                        c.drawRoundRect(body, 4.6f, 4.6f, stroke);
                        c.drawLine(12.0f, 9.0f, 12.0f, 19.2f, stroke);
                        c.drawLine(7.4f, 10.8f, 4.8f, 9.6f, stroke);
                        c.drawLine(7.4f, 14.0f, 4.4f, 14.0f, stroke);
                        c.drawLine(7.6f, 17.2f, 5.0f, 18.6f, stroke);
                        c.drawLine(16.6f, 10.8f, 19.2f, 9.6f, stroke);
                        c.drawLine(16.6f, 14.0f, 19.6f, 14.0f, stroke);
                        c.drawLine(16.4f, 17.2f, 19.0f, 18.6f, stroke);
                        break;
                    }
                    case ICON_VAULT: {
                        stroke.setStrokeWidth(1.9f);
                        RectF box = new RectF(4.4f, 4.8f, 19.6f, 19.2f);
                        c.drawRoundRect(box, 3.0f, 3.0f, stroke);
                        c.drawLine(7.2f, 19.2f, 7.2f, 20.6f, stroke);
                        c.drawLine(16.8f, 19.2f, 16.8f, 20.6f, stroke);
                        c.drawCircle(12.2f, 12.0f, 3.4f, stroke);
                        c.drawCircle(12.2f, 12.0f, 1.1f, fill);
                        c.drawLine(12.2f, 7.5f, 12.2f, 8.6f, stroke);
                        c.drawLine(12.2f, 15.4f, 12.2f, 16.5f, stroke);
                        c.drawLine(7.7f, 12.0f, 8.8f, 12.0f, stroke);
                        c.drawLine(15.6f, 12.0f, 16.7f, 12.0f, stroke);
                        break;
                    }
                    case ICON_BACKUP: {
                        stroke.setStrokeWidth(1.9f);
                        Path tray = new Path();
                        tray.moveTo(4.6f, 15.2f);
                        tray.lineTo(4.6f, 17.6f);
                        tray.quadTo(4.6f, 19.4f, 6.4f, 19.4f);
                        tray.lineTo(17.6f, 19.4f);
                        tray.quadTo(19.4f, 19.4f, 19.4f, 17.6f);
                        tray.lineTo(19.4f, 15.2f);
                        c.drawPath(tray, stroke);

                        c.drawLine(9.0f, 14.4f, 9.0f, 5.2f, stroke);
                        Path upHead = new Path();
                        upHead.moveTo(6.4f, 7.8f);
                        upHead.lineTo(9.0f, 5.2f);
                        upHead.lineTo(11.6f, 7.8f);
                        c.drawPath(upHead, stroke);

                        c.drawLine(15.0f, 5.2f, 15.0f, 14.4f, stroke);
                        Path downHead = new Path();
                        downHead.moveTo(12.4f, 11.8f);
                        downHead.lineTo(15.0f, 14.4f);
                        downHead.lineTo(17.6f, 11.8f);
                        c.drawPath(downHead, stroke);
                        break;
                    }
                    case ICON_PALETTE: {
                        c.drawCircle(12f, 12f, 8.2f, stroke);
                        c.drawCircle(9.0f, 9.5f, 1.3f, fill);
                        c.drawCircle(14.5f, 9.0f, 1.3f, fill);
                        c.drawCircle(15.5f, 13.8f, 1.3f, fill);
                        c.drawCircle(9.2f, 14.5f, 1.3f, fill);
                        break;
                    }
                    case ICON_RESTART:
                    default: {
                        RectF arc = new RectF(5.5f, 5.5f, 18.5f, 18.5f);
                        c.drawArc(arc, -45f, 290f, false, stroke);
                        Path arrow = new Path();
                        arrow.moveTo(15.2f, 4.2f);
                        arrow.lineTo(19.6f, 5.0f);
                        arrow.lineTo(17.6f, 9.2f);
                        arrow.close();
                        c.drawPath(arrow, fill);
                        break;
                    }
                }
            }
        };
    }

    private static int lightenColor(int color, float factor) {
        int a = Color.alpha(color);
        int r = Math.min(255, Math.round(Color.red(color) + (255 - Color.red(color)) * factor));
        int g = Math.min(255, Math.round(Color.green(color) + (255 - Color.green(color)) * factor));
        int b = Math.min(255, Math.round(Color.blue(color) + (255 - Color.blue(color)) * factor));
        return Color.argb(a, r, g, b);
    }

    /** Base 24x24 scalable canvas vector drawable with optional RTL mirroring. */
    public abstract static class VectorDrawable24 extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean autoMirror;
        private final boolean forceMirror;

        public VectorDrawable24(int color, boolean autoMirror) {
            this(color, autoMirror, false);
        }

        public VectorDrawable24(int color, boolean autoMirror, boolean forceMirror) {
            this.autoMirror = autoMirror;
            this.forceMirror = forceMirror;
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(color);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(color);
        }

        protected abstract void draw24(Canvas c, Paint fill, Paint stroke);

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.width() <= 0 || b.height() <= 0) return;
            float sx = b.width() / 24f;
            float sy = b.height() / 24f;
            canvas.save();
            canvas.translate(b.left, b.top);
            if (forceMirror || (autoMirror && getLayoutDirection() == View.LAYOUT_DIRECTION_RTL)) {
                canvas.translate(b.width(), 0);
                canvas.scale(-sx, sy);
            } else {
                canvas.scale(sx, sy);
            }
            draw24(canvas, fill, stroke);
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { fill.setAlpha(alpha); stroke.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); stroke.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
