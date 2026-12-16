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
import com.magiii.televipnext.design.custom.CustomMediaCache;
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

    private static final float[][] SUN_RAYS = {
            {12f, 2.6f, 12f, 5.0f},
            {12f, 19.0f, 12f, 21.4f},
            {2.6f, 12f, 5.0f, 12f},
            {19.0f, 12f, 21.4f, 12f},
            {5.35f, 5.35f, 7.05f, 7.05f},
            {16.95f, 16.95f, 18.65f, 18.65f},
            {18.65f, 5.35f, 16.95f, 7.05f},
            {7.05f, 16.95f, 5.35f, 18.65f}
    };

    private UiVectorIcons() {}

    public static Drawable backArrow(int color) {
        return new VectorDrawable24(color, true, false) {
            {
                path1.moveTo(11.5f, 5.5f);
                path1.lineTo(5f, 12f);
                path1.lineTo(11.5f, 18.5f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.1f);
                c.drawLine(19f, 12f, 5f, 12f, stroke);
                c.drawPath(path1, stroke);
            }
        };
    }

    public static Drawable moonIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(20.2f, 14.8f);
                path1.cubicTo(19.0f, 15.2f, 17.7f, 15.4f, 16.4f, 15.4f);
                path1.cubicTo(11.5f, 15.4f, 7.6f, 11.5f, 7.6f, 6.6f);
                path1.cubicTo(7.6f, 5.3f, 7.9f, 4.1f, 8.3f, 3.0f);
                path1.cubicTo(5.0f, 4.2f, 2.7f, 7.4f, 2.7f, 11.2f);
                path1.cubicTo(2.7f, 16.0f, 6.6f, 19.9f, 11.4f, 19.9f);
                path1.cubicTo(15.3f, 19.9f, 18.6f, 17.7f, 20.2f, 14.8f);
                path1.close();
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                c.drawPath(path1, fill);
            }
        };
    }

    public static Drawable sunIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                c.drawCircle(12f, 12f, 4.2f, fill);
                for (float[] r : SUN_RAYS) {
                    c.drawLine(r[0], r[1], r[2], r[3], stroke);
                }
            }
        };
    }

    public static Drawable restartIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                rect.set(4.8f, 4.8f, 19.2f, 19.2f);
                path1.moveTo(15.2f, 3.6f);
                path1.lineTo(19.8f, 4.6f);
                path1.lineTo(17.8f, 9.0f);
                path1.close();
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.1f);
                c.drawArc(rect, -45f, 290f, false, stroke);
                c.drawPath(path1, fill);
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
            {
                path1.moveTo(5.2f, 12.6f);
                path1.lineTo(9.8f, 17.2f);
                path1.lineTo(18.8f, 7.6f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.3f);
                c.drawPath(path1, stroke);
            }
        };
    }

    public static Drawable arrowUpIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(12.0f, 18.5f);
                path1.lineTo(12.0f, 5.8f);
                path2.moveTo(6.5f, 11.2f);
                path2.lineTo(12.0f, 5.6f);
                path2.lineTo(17.5f, 11.2f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.3f);
                c.drawPath(path1, stroke);
                c.drawPath(path2, stroke);
            }
        };
    }

    public static Drawable stopIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                rect.set(7.2f, 7.2f, 16.8f, 16.8f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                c.drawRoundRect(rect, 2.2f, 2.2f, fill);
            }
        };
    }

    public static Drawable copyIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                rect.set(8.6f, 8.6f, 19.2f, 19.8f);
                path1.moveTo(15.4f, 8.6f);
                path1.lineTo(15.4f, 6.2f);
                path1.quadTo(15.4f, 4.4f, 13.6f, 4.4f);
                path1.lineTo(6.6f, 4.4f);
                path1.quadTo(4.8f, 4.4f, 4.8f, 6.2f);
                path1.lineTo(4.8f, 13.8f);
                path1.quadTo(4.8f, 15.6f, 6.6f, 15.6f);
                path1.lineTo(8.6f, 15.6f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                c.drawRoundRect(rect, 2.2f, 2.2f, stroke);
                c.drawPath(path1, stroke);
            }
        };
    }

    public static Drawable insertIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(19.0f, 6.5f);
                path1.lineTo(19.0f, 12.2f);
                path1.quadTo(19.0f, 14.2f, 17.0f, 14.2f);
                path1.lineTo(6.0f, 14.2f);
                path2.moveTo(10.0f, 10.2f);
                path2.lineTo(5.6f, 14.2f);
                path2.lineTo(10.0f, 18.2f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                c.drawPath(path1, stroke);
                c.drawPath(path2, stroke);
            }
        };
    }

    public static Drawable quoteIcon(int color) {
        return new VectorDrawable24(color, false) {
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                c.drawLine(5.5f, 6.5f, 5.5f, 17.5f, stroke);
                c.drawLine(10.0f, 8.2f, 19.0f, 8.2f, stroke);
                c.drawLine(10.0f, 12.2f, 18.2f, 12.2f, stroke);
                c.drawLine(10.0f, 16.2f, 15.6f, 16.2f, stroke);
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
            {
                path1.moveTo(9.2f, 6.0f);
                path1.lineTo(15.2f, 12.0f);
                path1.lineTo(9.2f, 18.0f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                c.drawPath(path1, stroke);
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
                rect.set(3.8f, 3.8f, 10.2f, 10.2f);
                c.drawRoundRect(rect, r, r, stroke);
                rect.set(13.8f, 3.8f, 20.2f, 10.2f);
                c.drawRoundRect(rect, r, r, stroke);
                rect.set(3.8f, 13.8f, 10.2f, 20.2f);
                c.drawRoundRect(rect, r, r, stroke);
                rect.set(13.8f, 13.8f, 20.2f, 20.2f);
                c.drawRoundRect(rect, r, r, stroke);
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
            {
                path1.moveTo(9.5f, 6.5f);
                path1.lineTo(15.0f, 12.0f);
                path1.lineTo(9.5f, 17.5f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                c.drawPath(path1, stroke);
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
            {
                path1.moveTo(6.0f, 9.2f);
                path1.lineTo(12.0f, 15.2f);
                path1.lineTo(18.0f, 9.2f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                c.drawPath(path1, stroke);
            }
        };
    }

    public static Drawable chevronUp(int color) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(6.0f, 14.8f);
                path1.lineTo(12.0f, 8.8f);
                path1.lineTo(18.0f, 14.8f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.2f);
                c.drawPath(path1, stroke);
            }
        };
    }

    public static Drawable pinIcon(int color, boolean filled) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(8.6f, 4.8f);
                path1.lineTo(15.4f, 4.8f);
                path1.lineTo(14.3f, 6.2f);
                path1.lineTo(14.0f, 10.4f);
                path1.lineTo(16.5f, 13.4f);
                path1.lineTo(7.5f, 13.4f);
                path1.lineTo(10.0f, 10.4f);
                path1.lineTo(9.7f, 6.2f);
                path1.close();
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                c.save();
                c.rotate(45f, 12f, 12f);
                if (filled) {
                    c.drawPath(path1, fill);
                    stroke.setStrokeWidth(1.6f);
                    c.drawPath(path1, stroke);
                } else {
                    stroke.setStrokeWidth(1.85f);
                    c.drawPath(path1, stroke);
                }
                stroke.setStrokeWidth(2.0f);
                c.drawLine(12.0f, 13.4f, 12.0f, 20.2f, stroke);
                c.restore();
            }
        };
    }

    public static Drawable eyeIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(3.0f, 12.0f);
                path1.quadTo(12.0f, 5.4f, 21.0f, 12.0f);
                path1.quadTo(12.0f, 18.6f, 3.0f, 12.0f);
                path1.close();
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                c.drawPath(path1, stroke);
                c.drawCircle(12.0f, 12.0f, 2.5f, stroke);
            }
        };
    }

    public static Drawable eyeOffIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(3.0f, 12.0f);
                path1.quadTo(12.0f, 5.4f, 21.0f, 12.0f);
                path1.quadTo(12.0f, 18.6f, 3.0f, 12.0f);
                path1.close();
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                c.drawPath(path1, stroke);
                c.drawCircle(12.0f, 12.0f, 2.3f, stroke);
                c.drawLine(4.5f, 4.5f, 19.5f, 19.5f, stroke);
            }
        };
    }

    public static Drawable editIcon(int color) {
        return new VectorDrawable24(color, false) {
            {
                path1.moveTo(4.5f, 19.5f);
                path1.lineTo(5.6f, 15.2f);
                path1.lineTo(15.8f, 5.0f);
                path1.lineTo(19.0f, 8.2f);
                path1.lineTo(8.8f, 18.4f);
                path1.close();
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.85f);
                c.drawPath(path1, stroke);
                c.drawLine(13.6f, 7.2f, 16.8f, 10.4f, stroke);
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
            {
                path1.moveTo(10.9f, 5.8f);
                path1.quadTo(9.4f, 10.6f, 4.2f, 13.6f);
                path2.moveTo(5.8f, 7.9f);
                path2.quadTo(8.2f, 10.9f, 11.5f, 13.2f);
                path3.moveTo(12.8f, 20.2f);
                path3.lineTo(16.7f, 10.4f);
                path3.lineTo(20.6f, 20.2f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(1.9f);
                c.drawLine(8.1f, 3.6f, 8.1f, 5.8f, stroke);
                c.drawLine(3.4f, 5.8f, 12.8f, 5.8f, stroke);
                c.drawPath(path1, stroke);
                c.drawPath(path2, stroke);
                c.drawPath(path3, stroke);
                c.drawLine(14.2f, 17.0f, 19.2f, 17.0f, stroke);
            }
        };
    }

    public static Drawable openInClientIcon(int color, boolean rtl) {
        return new VectorDrawable24(color, true, rtl) {
            {
                path1.moveTo(10.5f, 5.5f);
                path1.lineTo(6.4f, 5.5f);
                path1.quadTo(4.5f, 5.5f, 4.5f, 7.4f);
                path1.lineTo(4.5f, 17.6f);
                path1.quadTo(4.5f, 19.5f, 6.4f, 19.5f);
                path1.lineTo(16.6f, 19.5f);
                path1.quadTo(18.5f, 19.5f, 18.5f, 17.6f);
                path1.lineTo(18.5f, 13.5f);
                path2.moveTo(14.0f, 4.8f);
                path2.lineTo(19.2f, 4.8f);
                path2.lineTo(19.2f, 10.0f);
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.1f);
                c.drawPath(path1, stroke);
                c.drawLine(11.2f, 12.8f, 19.2f, 4.8f, stroke);
                c.drawPath(path2, stroke);
            }
        };
    }

    public static Drawable brandEmblemDrawable(SurfaceMaterial material, int cornerRadiusPx) {
        SurfaceMaterial m = material != null ? material : SurfaceMaterial.CLEAN;
        final AtmospherePack pack = AtmosphereEngine.resolveActivePack();
        final boolean hasCustomBadge = pack.isActive() && !pack.customBadgeBase64.isEmpty();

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
            private final Paint eyeCut = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                eyeCut.setColor(eyeColor);
                eyeCut.setStyle(Paint.Style.FILL);
                path1.moveTo(5.6f, 19.6f);
                path1.lineTo(5.6f, 10.6f);
                path1.cubicTo(5.6f, 5.9f, 8.6f, 3.6f, 12.0f, 3.6f);
                path1.cubicTo(15.4f, 3.6f, 18.4f, 5.9f, 18.4f, 10.6f);
                path1.lineTo(18.4f, 19.6f);
                path1.cubicTo(17.1f, 18.2f, 15.8f, 18.2f, 14.8f, 19.6f);
                path1.cubicTo(13.8f, 18.2f, 12.8f, 18.2f, 12.0f, 19.6f);
                path1.cubicTo(11.2f, 18.2f, 10.2f, 18.2f, 9.2f, 19.6f);
                path1.cubicTo(8.2f, 18.2f, 6.9f, 18.2f, 5.6f, 19.6f);
                path1.close();
            }
            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                if (hasAccessory) {
                    c.save();
                    c.translate(12f, 20.8f);
                    c.scale(0.84f, 0.84f);
                    c.translate(-12f, -20.8f);
                    c.drawPath(path1, fill);
                    c.drawCircle(9.8f, 10.8f, 1.35f, eyeCut);
                    c.drawCircle(14.2f, 10.8f, 1.35f, eyeCut);
                    c.restore();

                    AtmosphereArtwork.drawEmblemAccessory(c, pack.emblemHatStyle, 12.0f, 7.6f, 0.92f);
                } else {
                    c.drawPath(path1, fill);
                    c.drawCircle(9.8f, 10.8f, 1.35f, eyeCut);
                    c.drawCircle(14.2f, 10.8f, 1.35f, eyeCut);
                }
            }
        };

        LayerDrawable layer = new LayerDrawable(new Drawable[]{bg, fg});
        int inset = Math.max(2, Math.round(cornerRadiusPx * (hasAccessory ? 0.30f : 0.42f)));
        layer.setLayerInset(1, inset, inset, inset, inset);

        if (!hasCustomBadge) {
            return layer;
        }
        final String badgeKey = pack.customBadgeBase64;
        return new Drawable() {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            private final Path clip = new Path();
            private final RectF clipRect = new RectF();
            private int lastClipW = -1;
            private int lastClipH = -1;
            private volatile Bitmap bitmap = CustomMediaCache.getCached(badgeKey);
            private boolean decodeStarted = false;

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                if (b.isEmpty()) return;
                Bitmap bmp = bitmap;
                if (bmp == null && !decodeStarted) {
                    decodeStarted = true;
                    CustomMediaCache.decodeAsync(badgeKey, decoded -> {
                        if (decoded != null && !decoded.isRecycled()) {
                            bitmap = decoded;
                            invalidateSelf();
                        }
                    });
                }
                if (bmp != null && !bmp.isRecycled()) {
                    if (b.width() != lastClipW || b.height() != lastClipH) {
                        lastClipW = b.width();
                        lastClipH = b.height();
                        clipRect.set(b);
                        clip.reset();
                        clip.addRoundRect(clipRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW);
                    } else {
                        clipRect.set(b);
                    }
                    canvas.save();
                    canvas.clipPath(clip);
                    canvas.drawBitmap(bmp, null, clipRect, paint);
                    canvas.restore();
                } else {
                    layer.setBounds(b);
                    layer.draw(canvas);
                }
            }

            @Override public void setAlpha(int alpha) {
                paint.setAlpha(alpha);
                layer.setAlpha(alpha);
                invalidateSelf();
            }
            @Override public void setColorFilter(ColorFilter cf) {
                paint.setColorFilter(cf);
                layer.setColorFilter(cf);
                invalidateSelf();
            }
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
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
            {
                initIconGeometry(iconType);
            }

            private void initIconGeometry(int type) {
                switch (type) {
                    case ICON_GHOST:
                        path1.moveTo(2.5f, 12f);
                        path1.quadTo(12f, 4.5f, 21.5f, 12f);
                        path1.quadTo(12f, 19.5f, 2.5f, 12f);
                        break;
                    case ICON_MESSAGES:
                        path1.moveTo(4f, 6.5f);
                        path1.quadTo(4f, 4.5f, 6f, 4.5f);
                        path1.lineTo(18f, 4.5f);
                        path1.quadTo(20f, 4.5f, 20f, 6.5f);
                        path1.lineTo(20f, 15.0f);
                        path1.quadTo(20f, 17.0f, 18f, 17.0f);
                        path1.lineTo(9.2f, 17.0f);
                        path1.lineTo(5.2f, 20.3f);
                        path1.lineTo(5.8f, 17.0f);
                        path1.quadTo(4f, 17.0f, 4f, 15.0f);
                        path1.close();
                        break;
                    case ICON_MEDIA:
                        rect.set(4f, 5f, 20f, 19f);
                        path1.moveTo(6f, 17f);
                        path1.lineTo(10.5f, 12f);
                        path1.lineTo(13.5f, 15f);
                        path1.lineTo(16f, 12.5f);
                        path1.lineTo(18.5f, 17f);
                        path1.close();
                        break;
                    case ICON_CONNECTIONS:
                        path1.moveTo(13.5f, 3.2f);
                        path1.lineTo(6.2f, 13.0f);
                        path1.lineTo(11.6f, 13.0f);
                        path1.lineTo(10.2f, 20.8f);
                        path1.lineTo(17.8f, 10.6f);
                        path1.lineTo(12.3f, 10.6f);
                        path1.close();
                        break;
                    case ICON_STORIES:
                        path1.moveTo(10.2f, 8.5f);
                        path1.lineTo(16.2f, 12f);
                        path1.lineTo(10.2f, 15.5f);
                        path1.close();
                        break;
                    case ICON_SPARKLES:
                        path1.moveTo(10.5f, 4.0f);
                        path1.quadTo(10.8f, 10.2f, 17.0f, 10.5f);
                        path1.quadTo(10.8f, 10.8f, 10.5f, 17.0f);
                        path1.quadTo(10.2f, 10.8f, 4.0f, 10.5f);
                        path1.quadTo(10.2f, 10.2f, 10.5f, 4.0f);
                        path1.close();
                        path2.moveTo(17.5f, 13.5f);
                        path2.quadTo(17.7f, 16.3f, 20.5f, 16.5f);
                        path2.quadTo(17.7f, 16.7f, 17.5f, 19.5f);
                        path2.quadTo(17.3f, 16.7f, 14.5f, 16.5f);
                        path2.quadTo(17.3f, 16.3f, 17.5f, 13.5f);
                        path2.close();
                        break;
                    case ICON_TELEGRAM:
                        path1.moveTo(20.0f, 4.6f);
                        path1.lineTo(3.5f, 11.4f);
                        path1.lineTo(9.4f, 13.7f);
                        path1.lineTo(17.2f, 7.6f);
                        path1.lineTo(11.3f, 14.9f);
                        path1.lineTo(16.8f, 19.4f);
                        path1.close();
                        break;
                    case ICON_CODE:
                        path1.moveTo(8.5f, 7.5f);
                        path1.lineTo(4.2f, 12.0f);
                        path1.lineTo(8.5f, 16.5f);
                        path2.moveTo(15.5f, 7.5f);
                        path2.lineTo(19.8f, 12.0f);
                        path2.lineTo(15.5f, 16.5f);
                        break;
                    case ICON_UPDATE:
                        path1.moveTo(7.8f, 10.8f);
                        path1.lineTo(12.0f, 15.0f);
                        path1.lineTo(16.2f, 10.8f);
                        path2.moveTo(5.2f, 15.5f);
                        path2.lineTo(5.2f, 18.2f);
                        path2.quadTo(5.2f, 19.5f, 6.5f, 19.5f);
                        path2.lineTo(17.5f, 19.5f);
                        path2.quadTo(18.8f, 19.5f, 18.8f, 18.2f);
                        path2.lineTo(18.8f, 15.5f);
                        break;
                    case ICON_LANGUAGE:
                        rect.set(8.6f, 4.4f, 15.4f, 19.6f);
                        break;
                    case ICON_GLASS:
                        path1.moveTo(12.0f, 3.6f);
                        path1.cubicTo(15.6f, 8.2f, 18.2f, 11.4f, 18.2f, 14.5f);
                        path1.cubicTo(18.2f, 18.0f, 15.4f, 20.6f, 12.0f, 20.6f);
                        path1.cubicTo(8.6f, 20.6f, 5.8f, 18.0f, 5.8f, 14.5f);
                        path1.cubicTo(5.8f, 11.4f, 8.4f, 8.2f, 12.0f, 3.6f);
                        path1.close();
                        path2.moveTo(9.2f, 14.4f);
                        path2.quadTo(9.4f, 17.0f, 11.8f, 17.6f);
                        break;
                    case ICON_EXPERIMENTAL:
                        path1.moveTo(9.4f, 4.2f);
                        path1.lineTo(14.6f, 4.2f);
                        path1.moveTo(10.3f, 4.2f);
                        path1.lineTo(10.3f, 9.2f);
                        path1.lineTo(5.6f, 17.6f);
                        path1.quadTo(4.9f, 19.4f, 6.8f, 19.6f);
                        path1.lineTo(17.2f, 19.6f);
                        path1.quadTo(19.1f, 19.4f, 18.4f, 17.6f);
                        path1.lineTo(13.7f, 9.2f);
                        path1.lineTo(13.7f, 4.2f);
                        break;
                    case ICON_PREMIUM:
                        path1.moveTo(12.0f, 5.0f);
                        path1.lineTo(13.88f, 9.61f);
                        path1.lineTo(18.85f, 9.98f);
                        path1.lineTo(15.04f, 13.19f);
                        path1.lineTo(16.23f, 18.02f);
                        path1.lineTo(12.0f, 15.4f);
                        path1.lineTo(7.77f, 18.02f);
                        path1.lineTo(8.96f, 13.19f);
                        path1.lineTo(5.15f, 9.98f);
                        path1.lineTo(10.12f, 9.61f);
                        path1.close();
                        break;
                    case ICON_DEVICES:
                        rect.set(7.2f, 3.8f, 16.8f, 20.2f);
                        break;
                    case ICON_BUG:
                        rect.set(9.0f, 5.2f, 15.0f, 10.6f);
                        // body rect computed dynamically via set on path/rect if two rects needed
                        break;
                    case ICON_VAULT:
                        rect.set(4.4f, 4.8f, 19.6f, 19.2f);
                        break;
                    case ICON_BACKUP:
                        path1.moveTo(4.6f, 15.2f);
                        path1.lineTo(4.6f, 17.6f);
                        path1.quadTo(4.6f, 19.4f, 6.4f, 19.4f);
                        path1.lineTo(17.6f, 19.4f);
                        path1.quadTo(19.4f, 19.4f, 19.4f, 17.6f);
                        path1.lineTo(19.4f, 15.2f);
                        path2.moveTo(6.4f, 7.8f);
                        path2.lineTo(9.0f, 5.2f);
                        path2.lineTo(11.6f, 7.8f);
                        path3.moveTo(12.4f, 11.8f);
                        path3.lineTo(15.0f, 14.4f);
                        path3.lineTo(17.6f, 11.8f);
                        break;
                    case ICON_RESTART:
                        rect.set(5.5f, 5.5f, 18.5f, 18.5f);
                        path1.moveTo(15.2f, 4.2f);
                        path1.lineTo(19.6f, 5.0f);
                        path1.lineTo(17.6f, 9.2f);
                        path1.close();
                        break;
                    default:
                        break;
                }
            }

            @Override
            protected void draw24(Canvas c, Paint fill, Paint stroke) {
                stroke.setStrokeWidth(2.0f);
                switch (iconType) {
                    case ICON_GHOST:
                        c.drawPath(path1, stroke);
                        c.drawCircle(12f, 12f, 2.6f, fill);
                        c.drawLine(4.5f, 4.5f, 19.5f, 19.5f, stroke);
                        break;
                    case ICON_MESSAGES:
                        c.drawPath(path1, stroke);
                        c.drawLine(8.2f, 9.2f, 15.8f, 9.2f, stroke);
                        c.drawLine(8.2f, 12.6f, 13.4f, 12.6f, stroke);
                        break;
                    case ICON_MEDIA:
                        c.drawRoundRect(rect, 2.5f, 2.5f, stroke);
                        c.drawCircle(8.5f, 9.3f, 1.4f, fill);
                        c.drawPath(path1, fill);
                        break;
                    case ICON_CONNECTIONS:
                    case ICON_TELEGRAM:
                    case ICON_PREMIUM:
                        c.drawPath(path1, fill);
                        break;
                    case ICON_UI:
                    case ICON_PALETTE:
                        c.drawCircle(12f, 12f, 7.8f, stroke);
                        c.drawCircle(9.1f, 9.5f, 1.3f, fill);
                        c.drawCircle(14.3f, 8.9f, 1.3f, fill);
                        c.drawCircle(15.5f, 13.5f, 1.3f, fill);
                        c.drawCircle(9.8f, 14.8f, 1.45f, fill);
                        break;
                    case ICON_STORIES:
                        c.drawCircle(12f, 12f, 7.6f, stroke);
                        c.drawPath(path1, fill);
                        break;
                    case ICON_SPARKLES:
                        c.drawPath(path1, fill);
                        c.drawPath(path2, fill);
                        break;
                    case ICON_CODE:
                        stroke.setStrokeWidth(2.0f);
                        c.drawPath(path1, stroke);
                        c.drawPath(path2, stroke);
                        c.drawLine(13.4f, 6.0f, 10.6f, 18.0f, stroke);
                        break;
                    case ICON_UPDATE:
                        stroke.setStrokeWidth(2.1f);
                        c.drawLine(12.0f, 4.2f, 12.0f, 14.5f, stroke);
                        c.drawPath(path1, stroke);
                        c.drawPath(path2, stroke);
                        break;
                    case ICON_LANGUAGE:
                        stroke.setStrokeWidth(1.9f);
                        c.drawCircle(12f, 12f, 7.6f, stroke);
                        c.drawOval(rect, stroke);
                        c.drawLine(4.4f, 12f, 19.6f, 12f, stroke);
                        c.drawLine(5.8f, 8.2f, 18.2f, 8.2f, stroke);
                        c.drawLine(5.8f, 15.8f, 18.2f, 15.8f, stroke);
                        break;
                    case ICON_GLASS:
                        stroke.setStrokeWidth(1.9f);
                        c.drawPath(path1, stroke);
                        c.drawPath(path2, stroke);
                        break;
                    case ICON_EXPERIMENTAL:
                        stroke.setStrokeWidth(1.85f);
                        c.drawPath(path1, stroke);
                        c.drawLine(7.6f, 15.0f, 16.4f, 15.0f, stroke);
                        c.drawCircle(10.2f, 17.3f, 0.9f, fill);
                        c.drawCircle(13.5f, 16.9f, 0.7f, fill);
                        break;
                    case ICON_DEVICES:
                        stroke.setStrokeWidth(1.9f);
                        c.drawRoundRect(rect, 2.2f, 2.2f, stroke);
                        c.drawLine(10.5f, 6.2f, 13.5f, 6.2f, stroke);
                        c.drawLine(10.2f, 17.8f, 13.8f, 17.8f, stroke);
                        break;
                    case ICON_BUG:
                        stroke.setStrokeWidth(1.85f);
                        rect.set(9.0f, 5.2f, 15.0f, 10.6f);
                        c.drawArc(rect, 180f, 180f, false, stroke);
                        c.drawLine(10.2f, 5.6f, 8.6f, 3.6f, stroke);
                        c.drawLine(13.8f, 5.6f, 15.4f, 3.6f, stroke);
                        rect.set(7.4f, 8.2f, 16.6f, 19.6f);
                        c.drawRoundRect(rect, 4.6f, 4.6f, stroke);
                        c.drawLine(12.0f, 9.0f, 12.0f, 19.2f, stroke);
                        c.drawLine(7.4f, 10.8f, 4.8f, 9.6f, stroke);
                        c.drawLine(7.4f, 14.0f, 4.4f, 14.0f, stroke);
                        c.drawLine(7.6f, 17.2f, 5.0f, 18.6f, stroke);
                        c.drawLine(16.6f, 10.8f, 19.2f, 9.6f, stroke);
                        c.drawLine(16.6f, 14.0f, 19.6f, 14.0f, stroke);
                        c.drawLine(16.4f, 17.2f, 19.0f, 18.6f, stroke);
                        break;
                    case ICON_VAULT:
                        stroke.setStrokeWidth(1.9f);
                        c.drawRoundRect(rect, 3.0f, 3.0f, stroke);
                        c.drawLine(7.2f, 19.2f, 7.2f, 20.6f, stroke);
                        c.drawLine(16.8f, 19.2f, 16.8f, 20.6f, stroke);
                        c.drawCircle(12.2f, 12.0f, 3.4f, stroke);
                        c.drawCircle(12.2f, 12.0f, 1.1f, fill);
                        c.drawLine(12.2f, 7.5f, 12.2f, 8.6f, stroke);
                        c.drawLine(12.2f, 15.4f, 12.2f, 16.5f, stroke);
                        c.drawLine(7.7f, 12.0f, 8.8f, 12.0f, stroke);
                        c.drawLine(15.6f, 12.0f, 16.7f, 12.0f, stroke);
                        break;
                    case ICON_BACKUP:
                        stroke.setStrokeWidth(1.9f);
                        c.drawPath(path1, stroke);
                        c.drawLine(9.0f, 14.4f, 9.0f, 5.2f, stroke);
                        c.drawPath(path2, stroke);
                        c.drawLine(15.0f, 5.2f, 15.0f, 14.4f, stroke);
                        c.drawPath(path3, stroke);
                        break;
                    case ICON_RESTART:
                    default:
                        rect.set(5.5f, 5.5f, 18.5f, 18.5f);
                        c.drawArc(rect, -45f, 290f, false, stroke);
                        c.drawPath(path1, fill);
                        break;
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
        protected final Path path1 = new Path();
        protected final Path path2 = new Path();
        protected final Path path3 = new Path();
        protected final RectF rect = new RectF();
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
