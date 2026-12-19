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
    public void resolveTargetMaxRequestsHandlesCloudEncryptedAndUnknownSafely() {
        // Normal cloud big file (16 -> 30) and small file (64 -> 30)
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(16, Boolean.FALSE, null));
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(64, Boolean.FALSE, null));
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(1, Boolean.FALSE, null));

        // Secret Chat big file: tops up freeRequestIvs from 16 to 30 with 32-byte arrays
        ArrayList<byte[]> bigIvs = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            bigIvs.add(new byte[32]);
        }
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(16, Boolean.TRUE, bigIvs));
        assertEquals(30, bigIvs.size());
        for (byte[] iv : bigIvs) {
            assertNotNull(iv);
            assertEquals(32, iv.length);
        }

        // Secret Chat small file: already has 64 IV buffers, lowers maxRequestsCount to 30 without shrinking
        ArrayList<byte[]> smallIvs = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            smallIvs.add(new byte[32]);
        }
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(64, Boolean.TRUE, smallIvs));
        assertEquals(64, smallIvs.size());

        // Encrypted with unresolved IV pool: never raises above oldMaxReq
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(16, Boolean.TRUE, null));
        // Unknown encryption flag and null IV pool: clamp downward only
        assertEquals(16, UploadSpeed.resolveTargetMaxRequests(16, null, null));
        assertEquals(30, UploadSpeed.resolveTargetMaxRequests(64, null, null));
    }

    @Test
    public void applyBoostToOperationMaximizesNormalAndEncryptedUploads() {
        // 1. Slow-network small cloud upload gets full 512 KB / 30 reqs / 8 conns / slowNetwork cleared
        FakeUploadOp slowOp = new FakeUploadOp();
        slowOp.uploadChunkSize = 32 * 1024;
        slowOp.maxRequestsCount = 1;
        slowOp.uploadConnectionsCount = 4;
        slowOp.uploadRequestsPerConnection = new int[8];
        slowOp.isEncrypted = false;
        slowOp.slowNetwork = true;

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(slowOp));

        assertFalse(slowOp.slowNetwork);
        assertEquals(512 * 1024, slowOp.uploadChunkSize);
        assertEquals(30, slowOp.maxRequestsCount);
        assertEquals(8, slowOp.uploadConnectionsCount);

        // 2. Encrypted big upload gets 30 reqs + topped-up freeRequestIvs + 8 conns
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

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(encOp));

        assertEquals(512 * 1024, encOp.uploadChunkSize);
        assertEquals(30, encOp.maxRequestsCount);
        assertEquals(30, encOp.freeRequestIvs.size());
        assertEquals(8, encOp.uploadConnectionsCount);

        // 3. Already-started operation (readBuffer != null) is never mutated
        FakeUploadOp runningOp = new FakeUploadOp();
        runningOp.readBuffer = new byte[128 * 1024];
        runningOp.uploadChunkSize = 128 * 1024;
        runningOp.maxRequestsCount = 16;
        runningOp.uploadConnectionsCount = 4;
        runningOp.uploadRequestsPerConnection = new int[8];
        runningOp.slowNetwork = true;

        UploadSpeed.applyBoostToOperation(new FileUploadOperation(runningOp));

        assertTrue(runningOp.slowNetwork);
        assertEquals(128 * 1024, runningOp.uploadChunkSize);
        assertEquals(16, runningOp.maxRequestsCount);
        assertEquals(4, runningOp.uploadConnectionsCount);
    }

    @Test
    public void pumpSmallUploadQueueCoreCapsConcurrencyAndRollsBackOnFailure() {
        LinkedList<Object> queue = new LinkedList<>(Arrays.asList("op2", "op3", "op4", "op5", "op6"));
        List<Object> started = new ArrayList<>();
        List<Integer> writtenCounts = new ArrayList<>();

        // Starting from 1 active upload, pumps op2, op3, op4 up to maxConcurrent=4
        int count = UploadSpeed.pumpSmallUploadQueueCore(
                queue, 1, UploadSpeed.MAX_CONCURRENT_SMALL_UPLOADS,
                writtenCounts::add,
                op -> {
                    started.add(op);
                    return true;
                });

        assertEquals(4, count);
        assertEquals(Arrays.asList("op2", "op3", "op4"), started);
        assertEquals(Arrays.asList(2, 3, 4), writtenCounts);
        assertEquals(Arrays.asList("op5", "op6"), queue);

        // After one finishes (count drops to 3), next pump starts op5 only
        started.clear();
        count = UploadSpeed.pumpSmallUploadQueueCore(
                queue, 3, UploadSpeed.MAX_CONCURRENT_SMALL_UPLOADS,
                null,
                op -> {
                    started.add(op);
                    return true;
                });
        assertEquals(4, count);
        assertEquals(Arrays.asList("op5"), started);
        assertEquals(Arrays.asList("op6"), queue);

        // Failed starter rolls back counter and keeps draining next item
        queue.add("op7");
        started.clear();
        count = UploadSpeed.pumpSmallUploadQueueCore(
                queue, 3, UploadSpeed.MAX_CONCURRENT_SMALL_UPLOADS,
                null,
                op -> {
                    if ("op6".equals(op)) {
                        return false;
                    }
                    started.add(op);
                    return true;
                });
        assertEquals(4, count);
        assertEquals(Arrays.asList("op7"), started);
        assertTrue(queue.isEmpty());

        // Negative counter clamps safely to 0 before pumping
        LinkedList<Object> negQueue = new LinkedList<>(Arrays.asList("a", "b"));
        started.clear();
        count = UploadSpeed.pumpSmallUploadQueueCore(
                negQueue, -2, UploadSpeed.MAX_CONCURRENT_SMALL_UPLOADS,
                null,
                op -> {
                    started.add(op);
                    return true;
                });
        assertEquals(2, count);
        assertEquals(Arrays.asList("a", "b"), started);
    }
}
