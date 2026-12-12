package com.magiii.televipnext.virtuals.messenger;

import org.junit.Test;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public final class DispatchQueueTest {
    public static final class ik3 extends Thread {
        int removed;
        int posted;
        int delayed;
        public void a(Runnable runnable) { removed++; }
        public void b(Runnable runnable) { posted++; runnable.run(); }
        public boolean c(Runnable runnable, long delayMs) { delayed++; return true; }
    }

    public static final class BrokenFixtures {
        public static final class ik3 extends Thread {
            public void a(Runnable r) {}
            public boolean c(Runnable r, long millis) { return true; }
        }
    }

    public static class NormalQueue {
        int posted;
        public boolean postRunnable(Runnable r) {
            posted++;
            r.run();
            return true;
        }
        // Stale obfuscation may refer to c(Runnable,long), not a poster.
        public boolean c(Runnable r, long delayMs) { return false; }
    }

    public static class NoPostQueue {
        public boolean c(Runnable r, long delayMs) { return true; }
    }

    @Test public void runtimeUsesMappedRunnableSignature() {
        assertEquals("b", DispatchQueue.resolvePostRunnableName(ik3.class, "b"));
        ik3 host = new ik3();
        AtomicInteger count = new AtomicInteger();
        com.magiii.televipnext.xposed.ReflectHelper.callMethod(host,
                DispatchQueue.resolvePostRunnableName(ik3.class, "b"),
                (Runnable) count::incrementAndGet);
        assertEquals(1, host.posted);
        assertEquals(1, count.get());
        assertEquals(0, host.removed);
        assertEquals(0, host.delayed);
    }

    @Test public void ordinaryQueueIgnoresStaleIncorrectSignature() {
        NormalQueue host = new NormalQueue();
        assertEquals("postRunnable", DispatchQueue.resolvePostRunnableName(NormalQueue.class, "c"));
        new DispatchQueue(host).postRunnable(() -> {});
        assertEquals(1, host.posted);
    }

    @Test(expected = NoSuchMethodError.class)
    public void unknownQueueMustNotCallSomeOtherMethod() {
        DispatchQueue.resolvePostRunnableName(NoPostQueue.class, "c");
    }

    @Test(expected = NoSuchMethodError.class)
    public void malformedQueueCannotProceed() {
        DispatchQueue.resolvePostRunnableName(BrokenFixtures.ik3.class, "c");
    }

    @Test(expected = IllegalArgumentException.class)
    public void nullRunnableIsRejected() {
        new DispatchQueue(new ik3()).postRunnable(null);
    }
}
