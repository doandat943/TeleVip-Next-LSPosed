package com.magiii.televipnext.core.classes;

import org.junit.Test;

import static org.junit.Assert.assertFalse;

public class ClassLoadTest {

    @Test
    public void matchesTlDiscriminatorHandlesMissingFieldSafely() {
        Object target = new Object();
        assertFalse(ClassLoad.matchesTlDiscriminator(target, Object.class, "nonexistentField:1"));
        assertFalse(ClassLoad.matchesTlDiscriminator(target, Object.class, "nonexistentField:1"));
    }
}
