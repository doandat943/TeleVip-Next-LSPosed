package com.magiii.televipnext.features.media.management.neko;

import android.content.Context;
import android.widget.FrameLayout;

import org.junit.Test;

import static org.junit.Assert.*;

public final class NekogramMediaCellsTest {
    static final class Message {}

    static final class Single extends FrameLayout {
        Message bound;
        Single(Context context) { super(context); }
        public void checked(boolean enabled, boolean animate) {}
    }

    static final class Album extends FrameLayout {
        Message[] bound;
        Album(Context context) { super(context); }
        public void checked(int index, boolean enabled, boolean animate) {}
    }

    static final class Broken extends FrameLayout {
        Object bound;
        Broken(Context context) { super(context); }
        public void checked(boolean enabled, boolean animate) {}
    }

    @Test public void verifiesUniqueSingleMediaCellShape() {
        NekogramMediaCells.Checkbox binding = NekogramMediaCells.resolve(
                Single.class, Message.class, "bound", "checked");
        assertNotNull(binding);
        assertFalse(binding.album);
        assertEquals(Message.class, binding.bound.getType());
    }

    @Test public void verifiesNativeAlbumCellShape() {
        NekogramMediaCells.Checkbox binding = NekogramMediaCells.resolve(
                Album.class, Message.class, "bound", "checked");
        assertNotNull(binding);
        assertTrue(binding.album);
        assertEquals(Message[].class, binding.bound.getType());
    }

    @Test public void refusesAmbiguousOrOutdatedMappings() {
        assertNull(NekogramMediaCells.resolve(
                Broken.class, Message.class, "bound", "checked"));
        assertNull(NekogramMediaCells.resolve(
                Single.class, Message.class, "missing", "checked"));
        assertNull(NekogramMediaCells.resolve(
                Single.class, Message.class, "bound", "missing"));
    }
}
