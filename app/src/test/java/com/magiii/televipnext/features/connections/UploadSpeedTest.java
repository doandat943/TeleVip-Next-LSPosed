package com.magiii.televipnext.features.connections;

import com.magiii.televipnext.telegram.virtuals.messenger.FileUploadOperation;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class UploadSpeedTest {

    static class FakeUploadOp {
        byte[] readBuffer;
        int uploadChunkSize;
        int maxRequestsCount;
        int uploadConnectionsCount;
        int[] uploadRequestsPerConnection;
        boolean isEncrypted;
        boolean slowNetwork;
        ArrayList<byte[]> freeRequestIvs;
    }

    @Test
    public void modeHelpersReflectOffFastAndUltraPolicies() {
        assertEquals(0, UploadSpeed.maxRequestsForMode(UploadSpeed.MODE_OFF));
        assertEquals(16, UploadSpeed.maxRequestsForMode(UploadSpeed.MODE_FAST));
        assertEquals(30, UploadSpeed.maxRequestsForMode(UploadSpeed.MODE_ULTRA));

        assertEquals(1, UploadSpeed.maxConcurrentSmallUploadsForMode(UploadSpeed.MODE_OFF));
        assertEquals(2, UploadSpeed.maxConcurrentSmallUploadsForMode(UploadSpeed.MODE_FAST));
        assertEquals(4, UploadSpeed.maxConcurrentSmallUploadsForMode(UploadSpeed.MODE_ULTRA));

        assertFalse(UploadSpeed.shouldBypassSlowNetwork(UploadSpeed.MODE_OFF));
        assertFalse(UploadSpeed.shouldBypassSlowNetwork(UploadSpeed.MODE_FAST));
        assertTrue(UploadSpeed.shouldBypassSlowNetwork(UploadSpeed.MODE_ULTRA));
    }

    @Test
    public void resolveTargetChunkBytesRaisesValidSmallChunksTo512Kb() {
        assertEquals(512 * 1024, UploadSpeed.resolveTargetChunkBytes(32 * 1024));
        assertEquals(512 * 1024, UploadSpeed.resolveTargetChunkBytes(64 * 1024));
        assertEquals(512 * 1024, UploadSpeed.resolveTargetChunkBytes(128 * 1024));
        assertEquals(512 * 1024, UploadSpeed.resolveTargetChunkBytes(256 * 1024));
        assertEquals(512 * 1024, UploadSpeed.resolveTargetChunkBytes(512 * 1024));
        // Uninitialized or below-minimum values are left untouched
        assertEquals(0, UploadSpeed.resolveTargetChunkBytes(0));
        assertEquals(16 * 1024, UploadSpeed.resolveTargetChunkBytes(16 * 1024));
    }

    @Test
    public void resolveTargetConnectionsRespectsArrayLengthCeiling() {
        assertEquals(8, UploadSpeed.resolveTargetConnections(new int[8]));
        assertEquals(8, UploadSpeed.resolveTargetConnections(new int[12]));
        assertEquals(4, UploadSpeed.resolveTargetConnections(new int[4]));
        assertEquals(4, UploadSpeed.resolveTargetConnections(null));
        assertEquals(4, UploadSpeed.resolveTargetConnections(new int[0]));
    }

    @Test
    public void resolveTargetMaxRequestsHandlesFastUltraEncryptedAndUnknownSafely() {
        // MODE_FAST targets 16 in-flight requests (8 MB window)
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(16, UploadSpeed.MODE_FAST, Boolean.FALSE, null));
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(64, UploadSpeed.MODE_FAST, Boolean.FALSE, null));
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(1, UploadSpeed.MODE_FAST, Boolean.FALSE, null));

        // MODE_ULTRA targets 30 in-flight requests (15 MB window matching tgnet ceiling)
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(16, UploadSpeed.MODE_ULTRA, Boolean.FALSE, null));
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(64, UploadSpeed.MODE_ULTRA, Boolean.FALSE, null));
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(1, UploadSpeed.MODE_ULTRA, Boolean.FALSE, null));

        // Secret Chat big file in ULTRA: tops up freeRequestIvs from 16 to 30 with 32-byte arrays
        ArrayList<byte[]> bigIvs = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            bigIvs.add(new byte[32]);
        }
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(16, UploadSpeed.MODE_ULTRA, Boolean.TRUE, bigIvs));
        assertEquals(30, bigIvs.size());
        for (byte[] iv : bigIvs) {
            assertNotNull(iv);
            assertEquals(32, iv.length);
        }

        // Secret Chat small file: already has 64 IV buffers, clamps to mode target without shrinking
        ArrayList<byte[]> smallIvs = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            smallIvs.add(new byte[32]);
        }
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(64, UploadSpeed.MODE_FAST, Boolean.TRUE, smallIvs));
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(64, UploadSpeed.MODE_ULTRA, Boolean.TRUE, smallIvs));
        assertEquals(64, smallIvs.size());

        // Encrypted with unresolved IV pool: never raises above oldMaxReq
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(16, UploadSpeed.MODE_ULTRA, Boolean.TRUE, null));
        // Unknown encryption flag and null IV pool: clamp downward only
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(16, UploadSpeed.MODE_ULTRA, null, null));
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(64, UploadSpeed.MODE_ULTRA, null, null));
    }

    @Test
    public void applyBoostToOperationDifferentiatesOffFastAndUltraModes() {
        // 1. MODE_FAST on normal network: 512 KB, 16 reqs, 8 conns
        FakeUploadOp fastNormal = new FakeUploadOp();
        fastNormal.uploadChunkSize = 128 * 1024;
        fastNormal.maxRequestsCount = 64;
        fastNormal.uploadConnectionsCount = 4;
        fastNormal.uploadRequestsPerConnection = new int[8];
        fastNormal.isEncrypted = false;
        fastNormal.slowNetwork = false;

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(fastNormal), UploadSpeed.MODE_FAST);

        assertFalse(fastNormal.slowNetwork);
        assertEquals(512 * 1024, fastNormal.uploadChunkSize);
        assertEquals(16, fastNormal.maxRequestsCount);
        assertEquals(8, fastNormal.uploadConnectionsCount);

        // 2. MODE_FAST on genuine slowNetwork: preserves 32 KB / 1 req fallback cleanly
        FakeUploadOp fastSlow = new FakeUploadOp();
        fastSlow.uploadChunkSize = 32 * 1024;
        fastSlow.maxRequestsCount = 1;
        fastSlow.uploadConnectionsCount = 4;
        fastSlow.uploadRequestsPerConnection = new int[8];
        fastSlow.isEncrypted = false;
        fastSlow.slowNetwork = true;

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(fastSlow), UploadSpeed.MODE_FAST);

        assertTrue(fastSlow.slowNetwork);
        assertEquals(32 * 1024, fastSlow.uploadChunkSize);
        assertEquals(1, fastSlow.maxRequestsCount);
        assertEquals(4, fastSlow.uploadConnectionsCount);

        // 3. MODE_ULTRA on slowNetwork: clears slowNetwork and pushes 512 KB / 30 reqs / 8 conns
        FakeUploadOp ultraSlow = new FakeUploadOp();
        ultraSlow.uploadChunkSize = 32 * 1024;
        ultraSlow.maxRequestsCount = 1;
        ultraSlow.uploadConnectionsCount = 4;
        ultraSlow.uploadRequestsPerConnection = new int[8];
        ultraSlow.isEncrypted = false;
        ultraSlow.slowNetwork = true;

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(ultraSlow), UploadSpeed.MODE_ULTRA);

        assertFalse(ultraSlow.slowNetwork);
        assertEquals(512 * 1024, ultraSlow.uploadChunkSize);
        assertEquals(30, ultraSlow.maxRequestsCount);
        assertEquals(8, ultraSlow.uploadConnectionsCount);

        // 4. MODE_ULTRA encrypted big upload: tops up freeRequestIvs to 30
        FakeUploadOp encOp = new FakeUploadOp();
        encOp.uploadChunkSize = 512 * 1024;
        encOp.maxRequestsCount = 16;
        encOp.uploadConnectionsCount = 4;
        encOp.uploadRequestsPerConnection = new int[8];
        encOp.isEncrypted = true;
        encOp.freeRequestIvs = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            encOp.freeRequestIvs.add(new byte[32]);
        }

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(encOp), UploadSpeed.MODE_ULTRA);

        assertEquals(512 * 1024, encOp.uploadChunkSize);
        assertEquals(30, encOp.maxRequestsCount);
        assertEquals(30, encOp.freeRequestIvs.size());
        assertEquals(8, encOp.uploadConnectionsCount);

        // 5. Already-started operation (readBuffer != null) or MODE_OFF is never mutated
        FakeUploadOp runningOp = new FakeUploadOp();
        runningOp.readBuffer = new byte[128 * 1024];
        runningOp.uploadChunkSize = 128 * 1024;
        runningOp.maxRequestsCount = 16;
        runningOp.uploadConnectionsCount = 4;
        runningOp.uploadRequestsPerConnection = new int[8];
        runningOp.slowNetwork = true;

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(runningOp), UploadSpeed.MODE_ULTRA);

        assertTrue(runningOp.slowNetwork);
        assertEquals(128 * 1024, runningOp.uploadChunkSize);
        assertEquals(16, runningOp.maxRequestsCount);
        assertEquals(4, runningOp.uploadConnectionsCount);
    }

    @Test
    public void pumpSmallUploadQueueCoreHonorsFastAndUltraCapsAndRollsBackOnFailure() {
        // MODE_FAST caps concurrent small uploads at 2
        LinkedList<Object> fastQueue = new LinkedList<>(Arrays.asList("op2", "op3", "op4"));
        List<Object> started = new ArrayList<>();
        int fastCount = UploadSpeed.pumpSmallUploadQueueCore(
                fastQueue, 1, UploadSpeed.maxConcurrentSmallUploadsForMode(UploadSpeed.MODE_FAST),
                null,
                op -> {
                    started.add(op);
                    return true;
                });
        assertEquals(2, fastCount);
        assertEquals(Arrays.asList("op2"), started);
        assertEquals(Arrays.asList("op3", "op4"), fastQueue);

        // MODE_ULTRA pumps up to 4 concurrent small uploads
        LinkedList<Object> queue = new LinkedList<>(Arrays.asList("op2", "op3", "op4", "op5", "op6"));
        started.clear();
        List<Integer> writtenCounts = new ArrayList<>();
        int count = UploadSpeed.pumpSmallUploadQueueCore(
                queue, 1, UploadSpeed.maxConcurrentSmallUploadsForMode(UploadSpeed.MODE_ULTRA),
                writtenCounts::add,
                op -> {
                    started.add(op);
                    return true;
                });

        assertEquals(4, count);
        assertEquals(Arrays.asList("op2", "op3", "op4"), started);
        assertEquals(Arrays.asList(2, 3, 4), writtenCounts);
        assertEquals(Arrays.asList("op5", "op6"), queue);

        // Failed starter rolls back counter and keeps draining next item
        queue.add("op7");
        started.clear();
        count = UploadSpeed.pumpSmallUploadQueueCore(
                queue, 3, UploadSpeed.maxConcurrentSmallUploadsForMode(UploadSpeed.MODE_ULTRA),
                null,
                op -> {
                    if ("op5".equals(op)) {
                        return false;
                    }
                    started.add(op);
                    return true;
                });
        assertEquals(4, count);
        assertEquals(Arrays.asList("op6"), started);
        assertEquals(Arrays.asList("op7"), queue);

        // Negative counter clamps safely to 0 before pumping
        LinkedList<Object> negQueue = new LinkedList<>(Arrays.asList("a", "b"));
        started.clear();
        count = UploadSpeed.pumpSmallUploadQueueCore(
                negQueue, -2, UploadSpeed.maxConcurrentSmallUploadsForMode(UploadSpeed.MODE_ULTRA),
                null,
                op -> {
                    started.add(op);
                    return true;
                });
        assertEquals(2, count);
        assertEquals(Arrays.asList("a", "b"), started);
    }
}
