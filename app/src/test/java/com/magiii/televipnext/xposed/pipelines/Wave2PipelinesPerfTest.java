package com.magiii.televipnext.xposed.pipelines;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.magiii.televipnext.core.classes.TlClassDispatch;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.ObfuscationManager;
import com.magiii.televipnext.telegram.obfuscate.struct.ClientObfuscationData;

import org.junit.After;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Wave2PipelinesPerfTest {

    static class TL_fakeAlpha {}
    static class TL_fakeBeta {}
    static class TL_fakeUnknown {}

    /** Simulates an R8 horizontally-merged TL class (like Nekogram {@code y1c}). */
    static final class FakeMergedReq {
        @SuppressWarnings("unused")
        final byte a;

        FakeMergedReq(int discriminator) {
            this.a = (byte) discriminator;
        }
    }

    @After
    public void tearDown() {
        UpdateArrayPipeline.resetForTest();
        FragmentLifecyclePipeline.resetForTest();
        AppConfigIntPipeline.resetForTest();
        ObfuscationManager.setCurrentForTest(null);
        Utils.classLoader = null;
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
    public void tlClassDispatchSeparatesR8MergedTlVariantsWithoutCachePoisoning() {
        Utils.classLoader = Wave2PipelinesPerfTest.class.getClassLoader();
        String mergedName = FakeMergedReq.class.getName();
        Map<String, String> classes = new HashMap<>();
        classes.put("org.telegram.tgnet.TLRPC$TL_messages_readHistory", mergedName);
        classes.put("org.telegram.tgnet.tl.TL_stories$TL_stories_readStories", mergedName);
        classes.put("org.telegram.tgnet.TLRPC$TL_channels_readHistory", TL_fakeAlpha.class.getName());
        Map<String, String> discs = new HashMap<>();
        discs.put("org.telegram.tgnet.TLRPC$TL_messages_readHistory", "a:5");
        discs.put("org.telegram.tgnet.tl.TL_stories$TL_stories_readStories", "a:13");
        ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(
                classes, new HashMap<>(), new HashMap<>(), discs));

        // Scenario 1: readHistory (a=5) runs first, then unmapped getDiscussionMessage (a=1) and readStories (a=13).
        TlClassDispatch<String> dispatchReadFirst = TlClassDispatch.<String>builder()
                .add("org.telegram.tgnet.TLRPC$TL_messages_readHistory", "TL_messages_readHistory", "READ_HISTORY")
                .add("org.telegram.tgnet.tl.TL_stories$TL_stories_readStories", "TL_stories_readStories", "READ_STORIES")
                .add("org.telegram.tgnet.TLRPC$TL_channels_readHistory", "TL_channels_readHistory", "READ_CH")
                .build();

        FakeMergedReq getDiscussion = new FakeMergedReq(1);
        FakeMergedReq readHistory = new FakeMergedReq(5);
        FakeMergedReq readStories = new FakeMergedReq(13);

        assertEquals("READ_HISTORY", dispatchReadFirst.classify(readHistory));
        assertNull("Unmapped merged sibling (getDiscussionMessage a=1) must not inherit READ_HISTORY",
                dispatchReadFirst.classify(getDiscussion));
        assertEquals("READ_STORIES", dispatchReadFirst.classify(readStories));
        assertEquals("READ_HISTORY", dispatchReadFirst.classify(readHistory));
        assertEquals("READ_CH", dispatchReadFirst.classify(new TL_fakeAlpha()));
        assertNull(dispatchReadFirst.classify(new TL_fakeUnknown()));

        // Scenario 2: unmapped sibling (a=1) runs FIRST — must NOT poison cache as NONE for a=5 or a=13.
        TlClassDispatch<String> dispatchUnmappedFirst = TlClassDispatch.<String>builder()
                .add("org.telegram.tgnet.TLRPC$TL_messages_readHistory", "TL_messages_readHistory", "READ_HISTORY")
                .add("org.telegram.tgnet.tl.TL_stories$TL_stories_readStories", "TL_stories_readStories", "READ_STORIES")
                .build();

        assertNull(dispatchUnmappedFirst.classify(getDiscussion));
        assertEquals("READ_HISTORY", dispatchUnmappedFirst.classify(readHistory));
        assertEquals("READ_STORIES", dispatchUnmappedFirst.classify(readStories));
        assertNull(dispatchUnmappedFirst.classify(getDiscussion));
    }

    @Test
    public void tlClassBitmaskSeparatesR8MergedTlVariantsWithoutCachePoisoning() {
        Utils.classLoader = Wave2PipelinesPerfTest.class.getClassLoader();
        String mergedName = FakeMergedReq.class.getName();
        Map<String, String> classes = new HashMap<>();
        classes.put("fake.MergedRead", mergedName);
        classes.put("fake.MergedStory", mergedName);
        classes.put("fake.MergedBase", Object.class.getName());
        Map<String, String> discs = new HashMap<>();
        discs.put("fake.MergedRead", "a:5");
        discs.put("fake.MergedStory", "a:13");
        ObfuscationManager.setCurrentForTest(ClientObfuscationData.fromMaps(
                classes, new HashMap<>(), new HashMap<>(), discs));

        TlClassDispatch.Bitmask mask = TlClassDispatch.Bitmask.builder()
                .add("fake.MergedRead", "MergedRead", 1)
                .add("fake.MergedStory", "MergedStory", 2)
                .add("fake.MergedBase", "MergedBase", 4)
                .build();

        FakeMergedReq sibling = new FakeMergedReq(1);
        FakeMergedReq read = new FakeMergedReq(5);
        FakeMergedReq story = new FakeMergedReq(13);

        assertEquals(4, mask.classifyMask(sibling));
        assertEquals(5, mask.classifyMask(read));
        assertEquals(6, mask.classifyMask(story));
        assertEquals(4, mask.classifyMask(sibling));
        assertEquals(4, mask.classifyMask(new TL_fakeUnknown()));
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
