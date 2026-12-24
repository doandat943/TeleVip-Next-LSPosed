package com.magiii.televipnext.core.reflect;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class MappedReflectTest {

    private static class BaseSample {
        private int count = 7;
        private long dialogId = -100123456L;
        private boolean active = true;
        private String title = "TeleVip";
        private Integer boxedInt = 42;
    }

    private static final class ChildSample extends BaseSample {
        private Object payload = "hello";
        private byte smallByte = 1;
        private short smallShort = 2;
        private char smallChar = 3;
        private long wideLong = 4L;

        @SuppressWarnings("unused")
        private String greet(String name) {
            return "Hi " + name;
        }
    }

    @Test
    public void readsAndWritesInheritedAndDirectFieldsSafely() {
        ChildSample sample = new ChildSample();

        assertTrue(MappedReflect.hasField(sample, "NonExistentClass", "count"));
        assertFalse(MappedReflect.hasField(sample, "NonExistentClass", "missingField"));
        assertEquals(7, MappedReflect.getInt(sample, "NonExistentClass", "count"));
        assertEquals(42, MappedReflect.getInt(sample, "NonExistentClass", "boxedInt"));
        assertEquals(99, MappedReflect.getInt(sample, "NonExistentClass", "missingField", 99));
        assertEquals(-100123456L, MappedReflect.getLong(sample, "NonExistentClass", "dialogId"));
        assertEquals(7L, MappedReflect.getLong(sample, "NonExistentClass", "count"));
        assertTrue(MappedReflect.getBoolean(sample, "NonExistentClass", "active"));
        assertFalse(MappedReflect.getBoolean(sample, "NonExistentClass", "missingBool", false));
        assertEquals("TeleVip", MappedReflect.getString(sample, "NonExistentClass", "title"));
        assertEquals("", MappedReflect.getStringOrEmpty(sample, "NonExistentClass", "missingStr"));
        assertEquals("hello", MappedReflect.getObject(sample, "NonExistentClass", "payload"));

        assertTrue(MappedReflect.setInt(sample, "NonExistentClass", "count", 15));
        assertTrue(MappedReflect.setInt(sample, "NonExistentClass", "smallByte", 12));
        assertTrue(MappedReflect.setInt(sample, "NonExistentClass", "smallShort", 300));
        assertTrue(MappedReflect.setInt(sample, "NonExistentClass", "smallChar", 65));
        assertTrue(MappedReflect.setInt(sample, "NonExistentClass", "wideLong", 900));
        assertTrue(MappedReflect.setLong(sample, "NonExistentClass", "dialogId", -100999L));
        assertTrue(MappedReflect.setBoolean(sample, "NonExistentClass", "active", false));
        assertTrue(MappedReflect.setObject(sample, "NonExistentClass", "title", "Updated"));
        assertFalse(MappedReflect.setInt(sample, "NonExistentClass", "missingField", 1));

        assertEquals(15, MappedReflect.getInt(sample, "NonExistentClass", "count"));
        assertEquals((byte) 12, sample.smallByte);
        assertEquals((short) 300, sample.smallShort);
        assertEquals((char) 65, sample.smallChar);
        assertEquals(900L, sample.wideLong);
        assertEquals(-100999L, MappedReflect.getLong(sample, "NonExistentClass", "dialogId"));
        assertFalse(MappedReflect.getBoolean(sample, "NonExistentClass", "active"));
        assertEquals("Updated", MappedReflect.getString(sample, "NonExistentClass", "title"));
    }

    @Test
    public void invokesMethodsAndHandlesNullTargetsSafely() {
        ChildSample sample = new ChildSample();
        assertEquals("Hi World", MappedReflect.invoke(sample, "NonExistentClass", "greet", "World"));
        assertNull(MappedReflect.invoke(sample, "NonExistentClass", "noSuchMethod"));

        assertNull(MappedReflect.getObject(null, "Any", "field"));
        assertNull(MappedReflect.getString(null, "Any", "field"));
        assertEquals(12, MappedReflect.getInt(null, "Any", "field", 12));
        assertEquals(34L, MappedReflect.getLong(null, "Any", "field", 34L));
        assertTrue(MappedReflect.getBoolean(null, "Any", "field", true));
        assertFalse(MappedReflect.setObject(null, "Any", "field", "x"));
    }
}
