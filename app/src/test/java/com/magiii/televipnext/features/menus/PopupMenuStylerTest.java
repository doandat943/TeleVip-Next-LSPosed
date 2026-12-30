package com.magiii.televipnext.features.menus;

import android.graphics.drawable.Drawable;
import android.widget.ImageView;
import android.widget.TextView;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PopupMenuStylerTest {

    public static class FakeSubItemWithThreeArg {
        CharSequence lastText;
        int lastIconRes = -1;
        Drawable lastDrawable;
        boolean setIconCalled;

        public void setTextAndIcon(CharSequence text, int iconRes, Drawable drawable) {
            this.lastText = text;
            this.lastIconRes = iconRes;
            this.lastDrawable = drawable;
        }

        public void setIcon(Drawable drawable) {
            this.setIconCalled = true;
            this.lastDrawable = drawable;
        }
    }

    public static class FakeSubItemIconOnly {
        Drawable lastDrawable;
        final ImageView imageView;
        final TextView textView;

        public FakeSubItemIconOnly(ImageView imageView, TextView textView) {
            this.imageView = imageView;
            this.textView = textView;
        }

        public void setIcon(Drawable drawable) {
            this.lastDrawable = drawable;
        }

        public ImageView getImageView() {
            return imageView;
        }

        public TextView getTextView() {
            return textView;
        }
    }

    private static class DummyDrawable extends Drawable {
        @Override
        public void draw(android.graphics.Canvas canvas) {}

        @Override
        public void setAlpha(int alpha) {}

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {}

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    @Test
    public void computeIconGutterPadding_preservesExistingLargerPaddingAndRespectsRtl() {
        assertArrayEquals(new int[]{129, 4, 12, 8},
                PopupMenuStyler.computeIconGutterPadding(0, 4, 12, 8, 129, false));
        assertArrayEquals(new int[]{150, 4, 12, 8},
                PopupMenuStyler.computeIconGutterPadding(150, 4, 12, 8, 129, false));
        assertArrayEquals(new int[]{12, 4, 129, 8},
                PopupMenuStyler.computeIconGutterPadding(12, 4, 0, 8, 129, true));
        assertArrayEquals(new int[]{12, 4, 160, 8},
                PopupMenuStyler.computeIconGutterPadding(12, 4, 160, 8, 129, true));
    }

    @Test
    public void applySubItemLeadingIcon_prefersThreeArgSetTextAndIcon() {
        FakeSubItemWithThreeArg subItem = new FakeSubItemWithThreeArg();
        PopupMenuStyler.SubItemMethods methods = PopupMenuStyler.resolveSubItemMethods(subItem.getClass());
        assertNotNull(methods);
        assertNotNull(methods.setTextAndIcon3);

        Drawable icon = new DummyDrawable();
        assertTrue(PopupMenuStyler.dispatchSubItemLeadingIcon(subItem, methods, "TeleVip Next", icon));

        assertEquals("TeleVip Next", subItem.lastText);
        assertEquals(0, subItem.lastIconRes);
        assertEquals(icon, subItem.lastDrawable);
        assertFalse("3-arg setTextAndIcon should handle icon directly without falling back to setIcon",
                subItem.setIconCalled);
    }

    @Test
    public void applySubItemLeadingIcon_fallsBackToSetIconWhenThreeArgMissing() {
        FakeSubItemIconOnly subItem = new FakeSubItemIconOnly(null, null);
        PopupMenuStyler.SubItemMethods methods = PopupMenuStyler.resolveSubItemMethods(subItem.getClass());
        assertNotNull(methods);
        assertNull(methods.setTextAndIcon3);
        assertNotNull(methods.setIcon);

        Drawable icon = new DummyDrawable();
        assertTrue(PopupMenuStyler.dispatchSubItemLeadingIcon(subItem, methods, "TeleVip Next", icon));

        assertTrue(subItem.lastDrawable == icon);
    }
}
