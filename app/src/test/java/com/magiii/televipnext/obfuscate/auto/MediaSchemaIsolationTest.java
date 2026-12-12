package com.magiii.televipnext.obfuscate.auto;

import org.junit.Test;

import static org.junit.Assert.*;

public final class MediaSchemaIsolationTest {
    @Test public void nekogramNeverReusesAnOldCommonMapperCache() {
        assertFalse(AutoMappingResolver.mediaCacheCompatible("tw.nekomimi.nekogram", 0));
        assertTrue(AutoMappingResolver.mediaCacheCompatible("tw.nekomimi.nekogram", 1));
        assertFalse(AutoMappingResolver.mediaCacheCompatible("tw.nekomimi.nekogram", 2));
    }

    @Test public void otherClientsKeepUsingTheSharedMappingSchema() {
        assertTrue(AutoMappingResolver.mediaCacheCompatible("org.telegram.messenger", 0));
        assertTrue(AutoMappingResolver.mediaCacheCompatible("uz.unnarsx.cherrygram", 0));
        assertTrue(AutoMappingResolver.mediaCacheCompatible(null, 0));
    }
}
