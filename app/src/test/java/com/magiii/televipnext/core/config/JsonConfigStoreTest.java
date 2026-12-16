package com.magiii.televipnext.core.config;

import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

public class JsonConfigStoreTest {

    static final class SampleState {
        boolean enabled;
        int limit = 10;
        String secret = "";

        SampleState copy() {
            SampleState c = new SampleState();
            c.enabled = enabled;
            c.limit = limit;
            c.secret = secret;
            return c;
        }
    }

    @Test
    public void cachesNormalizesTransformsMirrorsAndNotifiesListeners() {
        JsonConfigStore.InMemoryStorage mem = new JsonConfigStore.InMemoryStorage();
        JsonConfigStore<SampleState> store = JsonConfigStore
                .builder(SampleState.class, mem, SampleState::new)
                .copy(SampleState::copy)
                .normalizer(s -> {
                    if (s.limit < 1) s.limit = 1;
                    if (s.limit > 100) s.limit = 100;
                    if (s.secret == null) s.secret = "";
                })
                .beforeSave(s -> {
                    if (!s.secret.isEmpty() && !s.secret.startsWith("enc:")) {
                        s.secret = "enc:" + s.secret;
                    }
                    return s;
                })
                .afterLoad(s -> {
                    if (s.secret != null && s.secret.startsWith("enc:")) {
                        s.secret = s.secret.substring(4);
                    }
                    return s;
                })
                .mirrorEnabled(s -> s.enabled)
                .build();

        AtomicInteger notifications = new AtomicInteger(0);
        Runnable listener = notifications::incrementAndGet;
        store.addListener(listener);

        // Lazy default
        SampleState initial = store.get();
        assertFalse(initial.enabled);
        assertEquals(10, initial.limit);
        assertEquals(1, store.getVersion());

        // Update clamps value, mirrors enabled flag, transforms persisted secret, keeps plaintext in cache
        SampleState updated = store.update(s -> {
            s.enabled = true;
            s.limit = 500;
            s.secret = "my-api-key";
        });
        assertTrue(updated.enabled);
        assertEquals(100, updated.limit);
        assertEquals("my-api-key", updated.secret);
        assertEquals(Boolean.TRUE, mem.getMirrorEnabled());
        assertTrue(mem.readJson().contains("enc:my-api-key"));
        assertEquals(2, store.getVersion());
        assertEquals(1, notifications.get());

        // Copy does not mutate cached state
        SampleState copy = store.getCopy();
        assertNotSame(updated, copy);
        copy.limit = 5;
        assertEquals(100, store.get().limit);

        // Invalidate forces reload from storage and unprotects secret via afterLoad
        store.invalidateCache();
        assertEquals(3, store.getVersion());
        assertEquals(2, notifications.get());
        SampleState reloaded = store.get();
        assertTrue(reloaded.enabled);
        assertEquals(100, reloaded.limit);
        assertEquals("my-api-key", reloaded.secret);

        // Removing listener stops notifications; resetForTests clears everything
        store.removeListener(listener);
        store.update(s -> s.enabled = false);
        assertEquals(2, notifications.get());
        assertEquals(Boolean.FALSE, mem.getMirrorEnabled());

        store.resetForTests();
        assertEquals(1, store.getVersion());
    }

    @Test
    public void corruptJsonFallsBackCleanlyToDefaultState() {
        JsonConfigStore.InMemoryStorage mem = new JsonConfigStore.InMemoryStorage();
        mem.writeJson("{not-valid-json");
        JsonConfigStore<SampleState> store = JsonConfigStore
                .builder(SampleState.class, mem, SampleState::new)
                .build();

        SampleState state = store.get();
        assertFalse(state.enabled);
        assertEquals(10, state.limit);
    }

    @Test(timeout = 3000L)
    public void listenersInvokedOutsideStoreLockPreventingDeadlock() throws Exception {
        JsonConfigStore.InMemoryStorage mem = new JsonConfigStore.InMemoryStorage();
        JsonConfigStore<SampleState> store = JsonConfigStore
                .builder(SampleState.class, mem, SampleState::new)
                .copy(SampleState::copy)
                .build();

        final AtomicBoolean heldMonitorInListener = new AtomicBoolean(false);
        final CountDownLatch listenerRan = new CountDownLatch(1);
        store.addListener(() -> {
            heldMonitorInListener.set(Thread.holdsLock(store));
            // Also verify another thread can read store.get() while listener is running
            CountDownLatch readerDone = new CountDownLatch(1);
            Thread reader = new Thread(() -> {
                store.get();
                readerDone.countDown();
            });
            reader.start();
            try {
                assertTrue("Reader thread blocked by store lock during listener callback",
                        readerDone.await(2, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            listenerRan.countDown();
        });

        store.update(s -> s.enabled = true);
        assertTrue(listenerRan.await(2, TimeUnit.SECONDS));
        assertFalse("Listener must NOT be invoked while holding store monitor",
                heldMonitorInListener.get());
    }

    @Test
    public void updateIfChangedSkipsSaveOnNoOpAndPreservesConcurrentUpdates() throws Exception {
        JsonConfigStore.InMemoryStorage mem = new JsonConfigStore.InMemoryStorage();
        JsonConfigStore<SampleState> store = JsonConfigStore
                .builder(SampleState.class, mem, SampleState::new)
                .copy(SampleState::copy)
                .build();
        AtomicInteger notifications = new AtomicInteger(0);
        store.addListener(notifications::incrementAndGet);
        store.update(s -> s.limit = 0);
        int baseVersion = store.getVersion();
        int baseNotifs = notifications.get();

        // No-op mutator returns false -> version and listeners do not advance
        assertFalse(store.updateIfChanged(s -> false));
        assertEquals(baseVersion, store.getVersion());
        assertEquals(baseNotifs, notifications.get());

        int threadCount = 6;
        int incrementsPerThread = 25;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);
        for (int t = 0; t < threadCount; t++) {
            new Thread(() -> {
                try {
                    start.await(2, TimeUnit.SECONDS);
                    for (int i = 0; i < incrementsPerThread; i++) {
                        store.updateIfChanged(s -> {
                            s.limit += 1;
                            return true;
                        });
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        start.countDown();
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals(threadCount * incrementsPerThread, store.get().limit);
    }

    @Test
    public void notReadyAdapterDoesNotCacheDefaultsAndFailedWriteDoesNotMutateStore() {
        final boolean[] ready = {false};
        final boolean[] allowWrite = {true};
        final String[] backing = {null};
        JsonConfigStore.StorageAdapter adapter = new JsonConfigStore.StorageAdapter() {
            @Override
            public boolean isReady() {
                return ready[0];
            }

            @Override
            public String readJson() {
                return backing[0];
            }

            @Override
            public boolean writeJson(String json) {
                if (!allowWrite[0]) return false;
                backing[0] = json;
                return true;
            }
        };

        JsonConfigStore<SampleState> store = JsonConfigStore
                .builder(SampleState.class, adapter, SampleState::new)
                .copy(SampleState::copy)
                .build();

        // While storage is not ready, get() returns defaults without pinning them into cachedState.
        SampleState early = store.get();
        assertEquals(10, early.limit);

        backing[0] = "{\"enabled\":true,\"limit\":77}";
        ready[0] = true;
        SampleState initialized = store.get();
        assertTrue(initialized.enabled);
        assertEquals(77, initialized.limit);

        // When writeJson fails (returns false), version/cachedState/listeners must remain unchanged.
        AtomicInteger notifications = new AtomicInteger(0);
        store.addListener(notifications::incrementAndGet);
        int prevVersion = store.getVersion();
        allowWrite[0] = false;

        SampleState updated = new SampleState();
        updated.limit = 999;
        assertFalse(store.save(updated));
        assertEquals(prevVersion, store.getVersion());
        assertEquals(0, notifications.get());
        assertEquals(77, store.get().limit);
    }

    @Test
    public void beforeSaveExceptionReturnsFalseWithoutCrashingOrCorruptingState() {
        JsonConfigStore.InMemoryStorage mem = new JsonConfigStore.InMemoryStorage();
        JsonConfigStore<SampleState> store = JsonConfigStore
                .builder(SampleState.class, mem, SampleState::new)
                .copy(SampleState::copy)
                .beforeSave(s -> {
                    throw new IllegalStateException("AndroidKeyStore encryption unavailable");
                })
                .build();

        int prevVersion = store.getVersion();
        SampleState updated = new SampleState();
        updated.limit = 42;
        assertFalse(store.save(updated));
        assertEquals(prevVersion, store.getVersion());
        assertEquals(10, store.get().limit);
    }
}
