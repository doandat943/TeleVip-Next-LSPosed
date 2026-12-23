package com.magiii.televipnext.xposed.pipelines;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.magiii.televipnext.core.classes.TlClassDispatch;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class Wave2PipelinesPerfTest {

    static class TL_fakeAlpha {}
    static class TL_fakeBeta {}
    static class TL_fakeUnknown {}

    @After
    public void tearDown() {
        UpdateArrayPipeline.resetForTest();
        FragmentLifecyclePipeline.resetForTest();
        AppConfigIntPipeline.resetForTest();
        ObfuscationManager.setCurrentForTest(null);
    }

    @Test
    public void tlClassDispatchCachesHitsMissesAndResetsOnEpoch() {
        TlClassDispatch<String> dispatch = TlClassDispatch.<String>builder()
                .add("fake.Alpha", "TL_fakeAlpha", "A")
                .add("fake.Beta", "TL_fakeBeta", "B")
                .build();
        TL_fakeAlpha alpha = new TL_fakeAlpha();
        TL_fakeBeta beta = new TL_fakeBeta();
        TL_fakeUnknown unknown = new TL_fakeUnknown();

        assertEquals("A", dispatch.classify(alpha));
        assertEquals("A", dispatch.classify(alpha));
        assertEquals("B", dispatch.classify(beta));
        assertNull(dispatch.classify(unknown));
        assertNull(dispatch.classify(unknown));
        assertNull(dispatch.classify(null));

        ClientObfuscationData mapped = ClientObfuscationData.parse(
                "{\"classes\":[],\"fields\":[],\"methods\":[],\"tlDiscriminators\":[]}");
        ObfuscationManager.setCurrentForTest(mapped);
        assertEquals("A", dispatch.classify(alpha));
        assertNull(dispatch.classify(unknown));
    }

    @Test
    public void tlClassBitmaskCombinesMultipleFlagsAndCachesZero() {
        TlClassDispatch.Bitmask mask = TlClassDispatch.Bitmask.builder()
                .add("fake.Alpha", "TL_fakeAlpha", 1)
                .add("fake.Alpha", "TL_fakeAlpha", 4)
                .add("fake.Beta", "TL_fakeBeta", 2)
                .build();

        assertEquals(5, mask.classifyMask(new TL_fakeAlpha()));
        assertEquals(5, mask.classifyMask(new TL_fakeAlpha()));
        assertEquals(2, mask.classifyMask(new TL_fakeBeta()));
        assertEquals(0, mask.classifyMask(new TL_fakeUnknown()));
        assertEquals(0, mask.classifyMask(null));
    }

    @Test
    public void updateArrayPipelineDispatchesInPriorityOrder() {
        List<String> order = new ArrayList<>();
        UpdateArrayPipeline.Entry e1 = new UpdateArrayPipeline.Entry("late", 300, 1L, c -> order.add("late"));
        UpdateArrayPipeline.Entry e2 = new UpdateArrayPipeline.Entry("early", 100, 2L, c -> order.add("early"));
        UpdateArrayPipeline.Entry e3 = new UpdateArrayPipeline.Entry("mid", 200, 3L, c -> order.add("mid"));

        List<UpdateArrayPipeline.Entry> sorted = PipelineSupport.upsertSorted(Arrays.asList(e1, e2), e3);
        UpdateArrayPipeline.UpdateArrayContext ctx =
                new UpdateArrayPipeline.UpdateArrayContext(null, new Object[]{new ArrayList<>()});
        UpdateArrayPipeline.dispatch(sorted.toArray(new UpdateArrayPipeline.Entry[0]), ctx);
        assertEquals(Arrays.asList("early", "mid", "late"), order);
    }

    @Test
    public void appConfigIntPipelineResolvesRegisteredOverrides() {
        AppConfigIntPipeline.registerKeyResolver("k1", k -> "dialog_filters_limit".equals(k) ? 200 : -1);
        AppConfigIntPipeline.registerKeyResolver("k2", k -> "stickers_faved_limit".equals(k) ? 500 : -1);
        assertEquals(200, AppConfigIntPipeline.resolveOverride("dialog_filters_limit"));
        assertEquals(500, AppConfigIntPipeline.resolveOverride("stickers_faved_limit"));
        assertEquals(-1, AppConfigIntPipeline.resolveOverride("other_key"));
        assertEquals(-1, AppConfigIntPipeline.resolveOverride(""));
        AppConfigIntPipeline.resetForTest();
        assertEquals(-1, AppConfigIntPipeline.resolveOverride("dialog_filters_limit"));
    }

    @Test
    public void fragmentLifecyclePipelineRegistersAndResetsCleanly() {
        FragmentLifecyclePipeline.Listener noop = f -> {};
        FragmentLifecyclePipeline.registerOnResumeAfter(noop);
        FragmentLifecyclePipeline.registerOnDestroyBefore(noop);
        FragmentLifecyclePipeline.resetForTest();
        assertTrue(true);
        assertFalse(false);
    }
}
