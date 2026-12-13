package com.magiii.televipnext.xposed.pipelines;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.magiii.televipnext.xposed.BaseMethodHook;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class HookPipelinesTest {

    @Before
    public void setUp() {
        OutgoingRpcPipeline.resetForTest();
        SendMessagePipeline.resetForTest();
        NotificationsPipeline.resetForTest();
    }

    @After
    public void tearDown() {
        OutgoingRpcPipeline.resetForTest();
        SendMessagePipeline.resetForTest();
        NotificationsPipeline.resetForTest();
    }

    @Test
    public void upsertSortedOrdersByPriorityThenSequenceAndReplacesExistingId() {
        List<OutgoingRpcPipeline.Entry> initial = Arrays.asList(
                new OutgoingRpcPipeline.Entry("b", 200, 1L, ctx -> {}),
                new OutgoingRpcPipeline.Entry("a", 100, 2L, ctx -> {}),
                new OutgoingRpcPipeline.Entry("c", 200, 3L, ctx -> {})
        );

        List<OutgoingRpcPipeline.Entry> updated = PipelineSupport.upsertSorted(
                initial,
                new OutgoingRpcPipeline.Entry("b", 50, 4L, ctx -> {}));

        assertEquals(3, updated.size());
        assertEquals("b", updated.get(0).id);
        assertEquals("a", updated.get(1).id);
        assertEquals("c", updated.get(2).id);
    }

    @Test
    public void outgoingRpcPipelineRespectsOrderExceptionIsolationAndCancellationModes() {
        List<String> trace = new ArrayList<>();
        List<OutgoingRpcPipeline.Entry> entries = Arrays.asList(
                new OutgoingRpcPipeline.Entry("first", 100, 1L, ctx -> trace.add("first")),
                new OutgoingRpcPipeline.Entry("boom", 150, 2L, ctx -> {
                    trace.add("boom");
                    throw new RuntimeException("simulated failure");
                }),
                new OutgoingRpcPipeline.Entry("canceller", 200, 3L, ctx -> {
                    trace.add("canceller");
                    ctx.cancelWithSyntheticId();
                }),
                new OutgoingRpcPipeline.Entry("afterCancel", 300, 4L, ctx -> trace.add("afterCancel"))
        );

        Object originalDelegate = new Object();
        Object replacementDelegate = new Object();
        OutgoingRpcPipeline.RpcContext intCtx = new OutgoingRpcPipeline.RpcContext(
                new Object(), 0, 0, new Object(), new Object[]{new Object(), originalDelegate}, 1, true);
        assertSame(originalDelegate, intCtx.getDelegate());
        intCtx.setDelegate(replacementDelegate);
        assertSame(replacementDelegate, intCtx.getDelegate());

        assertTrue(OutgoingRpcPipeline.dispatchBeforeSend(entries, intCtx));
        assertEquals(Arrays.asList("first", "boom", "canceller"), trace);
        assertTrue(intCtx.isCancelled());
        assertTrue(intCtx.getCancelResult() instanceof Integer);
        int firstId = (Integer) intCtx.getCancelResult();

        OutgoingRpcPipeline.RpcContext secondIntCtx = new OutgoingRpcPipeline.RpcContext(
                null, 0, 0, null, null, -1, true);
        assertNull(secondIntCtx.getDelegate());
        secondIntCtx.cancelWithSyntheticId();
        assertEquals(firstId + 1, ((Integer) secondIntCtx.getCancelResult()).intValue());

        OutgoingRpcPipeline.RpcContext voidCtx = new OutgoingRpcPipeline.RpcContext(
                null, 0, 0, null, new Object[0], 3, false);
        voidCtx.cancelWithSyntheticId();
        assertNull(voidCtx.getCancelResult());
        voidCtx.cancelVoid();
        assertNull(voidCtx.getCancelResult());
        voidCtx.cancel("custom");
        assertEquals("custom", voidCtx.getCancelResult());
    }

    @Test
    public void sendMessagePipelineShortCircuitsOnCancelAndIsolatesErrors() {
        List<String> trace = new ArrayList<>();
        List<SendMessagePipeline.Entry> entries = Arrays.asList(
                new SendMessagePipeline.Entry("one", 10, 1L, ctx -> trace.add("one")),
                new SendMessagePipeline.Entry("throws", 20, 2L, ctx -> {
                    trace.add("throws");
                    throw new IllegalStateException("bad interceptor");
                }),
                new SendMessagePipeline.Entry("stop", 30, 3L, ctx -> {
                    trace.add("stop");
                    ctx.cancel();
                }),
                new SendMessagePipeline.Entry("skipped", 40, 4L, ctx -> trace.add("skipped"))
        );

        SendMessagePipeline.SendContext ctx =
                new SendMessagePipeline.SendContext(new Object(), new Object(), null, 1);
        assertTrue(SendMessagePipeline.dispatchBeforeSend(entries, ctx));
        assertTrue(ctx.isCancelled());
        assertEquals(Arrays.asList("one", "throws", "stop"), trace);

        SendMessagePipeline.SendContext nonCancelled =
                new SendMessagePipeline.SendContext(new Object(), new Object(), null, 0);
        assertFalse(SendMessagePipeline.dispatchBeforeSend(
                Collections.singletonList(new SendMessagePipeline.Entry("ok", 10, 1L, c -> {})),
                nonCancelled));
        assertFalse(nonCancelled.isCancelled());
    }

    @Test
    public void notificationsPipelineSeparatesDropCompletelyFromSuppressNotification() {
        ArrayList<Object> raw = new ArrayList<>(Arrays.asList("hidden", "dnd", "normal"));
        NotificationsPipeline.NotificationContext ctx =
                new NotificationsPipeline.NotificationContext(null, 0, null, raw);

        AtomicInteger observerCount = new AtomicInteger();
        List<NotificationsPipeline.FilterEntry> filters = Arrays.asList(
                new NotificationsPipeline.FilterEntry("hidden", 100, 1L,
                        c -> c.dropCompletely("hidden"::equals)),
                new NotificationsPipeline.FilterEntry("dnd", 200, 2L,
                        c -> c.suppressNotificationMatching("dnd"::equals)),
                new NotificationsPipeline.FilterEntry("faulty", 250, 3L, c -> {
                    throw new RuntimeException("filter error");
                })
        );
        List<NotificationsPipeline.ObserverEntry> observers = Arrays.asList(
                new NotificationsPipeline.ObserverEntry("faultyObs", 100, 1L, c -> {
                    throw new RuntimeException("observer error");
                }),
                new NotificationsPipeline.ObserverEntry("autoReply", 200, 2L,
                        c -> observerCount.set(c.getObserverMessages().size()))
        );

        NotificationsPipeline.dispatchFilters(filters, ctx);
        NotificationsPipeline.dispatchObservers(observers, ctx);

        assertTrue(ctx.isNotifyModified());
        assertFalse(ctx.isSuppressAllNotifications());
        assertEquals(Collections.singletonList("normal"), ctx.getNotifyMessages());
        assertEquals(Arrays.asList("dnd", "normal"), ctx.getObserverMessages());
        assertEquals(2, observerCount.get());

        // Dropping the remaining item sets suppressAllNotifications while suppressNotificationMatching
        // across the rest leaves observerMessages intact
        NotificationsPipeline.NotificationContext emptyAfterSuppress =
                new NotificationsPipeline.NotificationContext(null, 0, null, new ArrayList<>(Arrays.asList("a", "b")));
        emptyAfterSuppress.suppressNotificationMatching(x -> true);
        assertTrue(emptyAfterSuppress.isSuppressAllNotifications());
        assertTrue(emptyAfterSuppress.getNotifyMessages().isEmpty());
        assertEquals(Arrays.asList("a", "b"), emptyAfterSuppress.getObserverMessages());
    }

    @Test
    public void dropCompletelyUsesIdentityFastPathWhenNotifyAndObserverShareList() {
        ArrayList<Object> shared = new ArrayList<>(Arrays.asList("drop-1", "keep", "drop-2"));
        NotificationsPipeline.NotificationContext ctx =
                new NotificationsPipeline.NotificationContext(null, 0, null, shared);

        AtomicInteger evaluations = new AtomicInteger(0);
        Predicate<Object> pred = obj -> {
            evaluations.incrementAndGet();
            return String.valueOf(obj).startsWith("drop-");
        };

        int removed = ctx.dropCompletely(pred);
        assertEquals(2, removed);
        assertEquals(3, evaluations.get());
        assertEquals(Collections.singletonList("keep"), ctx.getNotifyMessages());
        assertEquals(Collections.singletonList("keep"), ctx.getObserverMessages());
    }

    @Test
    public void methodHookParamInlineExtrasHandleZeroOneTwoAndSpillKeys() {
        BaseMethodHook.MethodHookParam param =
                new BaseMethodHook.MethodHookParam(null, this, new Object[]{"arg0"});
        assertNull(param.getObjectExtra("k0"));
        assertNull(param.getObjectExtra(null));

        param.setObjectExtra("k0", "v0");
        assertEquals("v0", param.getObjectExtra("k0"));

        param.setObjectExtra("k1", 123);
        param.setObjectExtra("k0", "v0-updated");
        assertEquals("v0-updated", param.getObjectExtra("k0"));
        assertEquals(123, param.getObjectExtra("k1"));

        // Spilling beyond 2 keys preserves inline entries and supports subsequent keys.
        param.setObjectExtra("k2", Boolean.TRUE);
        param.setObjectExtra("k3", "spill");
        assertEquals("v0-updated", param.getObjectExtra("k0"));
        assertEquals(123, param.getObjectExtra("k1"));
        assertEquals(Boolean.TRUE, param.getObjectExtra("k2"));
        assertEquals("spill", param.getObjectExtra("k3"));
        assertNull(param.getObjectExtra("missing"));
    }
}
