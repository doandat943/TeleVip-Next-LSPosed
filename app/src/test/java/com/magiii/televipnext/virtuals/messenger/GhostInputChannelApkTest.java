package com.magiii.televipnext.virtuals.messenger;

import com.magiii.televipnext.obfuscate.auto.DexScanner;
import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.util.Arrays;

import static org.junit.Assert.*;

public final class GhostInputChannelApkTest {
    @Test public void nekogram1346InputChannelAcceptsChatNotPeer() throws Exception {
        String apk = System.getenv("TELEVIP_NEKOGRAM_APK");
        Assume.assumeTrue(apk != null && new File(apk).isFile());
        DexScanner scanner = new DexScanner(apk);
        assertEquals("Lqmb;", scanner.getSuperClass("Lr7c;"));
        boolean mappedChat = false;
        boolean mappedLong = false;
        boolean chatLookup = false;
        for (DexScanner.MethodInfo m : scanner.getMethods("Lwi7;")) {
            if (m.isStatic && "i1".equals(m.name) && "Lqmb;".equals(m.returnDesc)
                    && Arrays.equals(m.paramDescs, new String[]{"Ljlb;"})) {
                mappedChat = true;
            }
            if (m.isStatic && "i1".equals(m.name) && "Lqmb;".equals(m.returnDesc)
                    && Arrays.equals(m.paramDescs, new String[]{"J"})) {
                mappedLong = true;
            }
            if (!m.isStatic && "Ljlb;".equals(m.returnDesc) &&
                    (Arrays.equals(m.paramDescs, new String[]{"J"})
                            || Arrays.equals(m.paramDescs, new String[]{"Ljava/lang/Long;"}))) {
                chatLookup = true;
            }
        }
        assertTrue("Nekogram's mapped input channel takes Chat", mappedChat);
        assertFalse("Nekogram unexpectedly accepts long in i1", mappedLong);
        assertTrue("Native cache lookup for Chat disappeared", chatLookup);
    }
}
