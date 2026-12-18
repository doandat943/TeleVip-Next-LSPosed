package com.magiii.televipnext.features.system;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class TelePremiumFileTransferTest {

    @SuppressWarnings("unused")
    private static final class FakeFileLoader {
        public static boolean checkUploadFileSize(int account, long length) {
            return length < 2_000_000_000L;
        }

        public boolean wrongInstanceCheck(int account, long length) {
            return false;
        }
    }

    @SuppressWarnings("unused")
    private static final class FakeFileUploadOp {
        private void startUploadRequest() {}
    }

    @SuppressWarnings("unused")
    private static final class FakeFileLoadOp {
        private void updateDownloadByteBudget() {}
    }

    @Test
    public void resolvesFileTransferRealPremiumGuardTargetsAndRejectsMismatchedSignatures() {
        Method checkSize = TelePremium.resolveFileTransferMethod(
                FakeFileLoader.class, "FileLoader", "checkUploadFileSize", "checkUploadFileSize",
                true, boolean.class, int.class, long.class);
        assertNotNull(checkSize);
        assertEquals("checkUploadFileSize", checkSize.getName());

        // Rejects non-static method when static is required
        assertNull(TelePremium.resolveFileTransferMethod(
                FakeFileLoader.class, "FileLoader", "wrongInstanceCheck", "wrongInstanceCheck",
                true, boolean.class, int.class, long.class));

        // Rejects mismatched return type
        assertNull(TelePremium.resolveFileTransferMethod(
                FakeFileLoader.class, "FileLoader", "checkUploadFileSize", "checkUploadFileSize",
                true, void.class, int.class, long.class));

        Method startUpload = TelePremium.resolveFileTransferMethod(
                FakeFileUploadOp.class, "FileUploadOperation", "startUploadRequest", "startUploadRequest",
                false, void.class);
        assertNotNull(startUpload);
        assertEquals("startUploadRequest", startUpload.getName());

        Method updateBudget = TelePremium.resolveFileTransferMethod(
                FakeFileLoadOp.class, "FileLoadOperation", "updateDownloadByteBudget", "updateDownloadByteBudget",
                false, void.class);
        assertNotNull(updateBudget);
        assertEquals("updateDownloadByteBudget", updateBudget.getName());
    }
}
