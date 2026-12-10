package com.magiii.televipnext.core.config;

import org.junit.Test;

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
}
