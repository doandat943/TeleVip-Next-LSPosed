package com.magiii.televipnext.telegram.virtuals.messenger;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class DispatchQueueTest {

    @SuppressWarnings("unused")
    private static final class FakeObfuscatedQueue {
        Runnable cancelled;
        Runnable posted;

        void a(Runnable r) {
            cancelled = r;
        }

        boolean b(Runnable r) {
            posted = r;
            return true;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakePlainQueue {
        Runnable posted;

        public boolean postRunnable(Runnable r) {
            posted = r;
            return true;
        }
    }

    @Test
    public void resolvePostRunnableName_prefersOwnerMappingOverGenericAndAvoidsUnmappedGuess() {
        assertEquals("b", DispatchQueue.resolvePostRunnableName(FakeObfuscatedQueue.class, "b", "a"));
        assertEquals("a", DispatchQueue.resolvePostRunnableName(FakeObfuscatedQueue.class, "missing", "a"));
        assertNull(DispatchQueue.resolvePostRunnableName(FakeObfuscatedQueue.class, "missing", "alsoMissing"));
        assertEquals("postRunnable", DispatchQueue.resolvePostRunnableName(FakePlainQueue.class, null, null));
    }
}
