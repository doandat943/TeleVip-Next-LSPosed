package com.magiii.televipnext.features.media.management;

import android.content.Context;
import android.widget.FrameLayout;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class SharedMediaCellsTest {
    static final class Message {}

    static final class Single extends FrameLayout {
        Message bound;

        Single(Context context) {
            super(context);
        }

        public void checked(boolean enabled, boolean animate) {}
    }

    static final class Album extends FrameLayout {
        Message[] bound;

        Album(Context context) {
            super(context);
        }

        public void checked(int index, boolean enabled, boolean animate) {}
    }

    static final class Broken extends FrameLayout {
        Object bound;

        Broken(Context context) {
            super(context);
        }

        public void checked(boolean enabled, boolean animate) {}
    }

    @Test
    public void verifiesUniqueSingleMediaCellShape() {
        SharedMediaCells.Checkbox binding = SharedMediaCells.resolve(
                Single.class, Message.class, "bound", "checked");
        assertNotNull(binding);
        assertFalse(binding.album);
        assertEquals(Message.class, binding.bound.getType());
    }

    @Test
    public void verifiesNativeAlbumCellShape() {
        SharedMediaCells.Checkbox binding = SharedMediaCells.resolve(
                Album.class, Message.class, "bound", "checked");
        assertNotNull(binding);
        assertTrue(binding.album);
        assertEquals(Message[].class, binding.bound.getType());
    }

    @Test
    public void refusesAmbiguousOrOutdatedMappings() {
        assertNull(SharedMediaCells.resolve(Broken.class, Message.class, "bound", "checked"));
        assertNull(SharedMediaCells.resolve(Single.class, Message.class, "missing", "checked"));
        assertNull(SharedMediaCells.resolve(Single.class, Message.class, "bound", "missing"));
    }
}
