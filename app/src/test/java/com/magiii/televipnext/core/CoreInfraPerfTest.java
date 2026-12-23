package com.magiii.televipnext.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.core.net.CoreHttpClient;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.ModuleStorage;
import com.magiii.televipnext.xposed.ReflectHelper;

import org.junit.Test;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

public class CoreInfraPerfTest {

    static class DummyTarget {
        public String greet(String name) {
            return "hi:" + name;
        }
    }

    @Test
    public void moduleStoragePoolsAreDaemonAndAllowCoreTimeout() throws Exception {
        ExecutorService io = ModuleStorage.ioPool();
        ExecutorService heavy = ModuleStorage.heavyIo();
        assertTrue(io instanceof ThreadPoolExecutor);
        assertTrue(heavy instanceof ThreadPoolExecutor);
        assertTrue(((ThreadPoolExecutor) io).allowsCoreThreadTimeOut());
        assertTrue(((ThreadPoolExecutor) heavy).allowsCoreThreadTimeOut());

        Future<Boolean> ioDaemon = io.submit(() -> Thread.currentThread().isDaemon());
        Future<Boolean> heavyDaemon = heavy.submit(() -> Thread.currentThread().isDaemon());
        assertTrue(ioDaemon.get(5, TimeUnit.SECONDS));
        assertTrue(heavyDaemon.get(5, TimeUnit.SECONDS));
    }

    @Test
    public void coreHttpClientSharesConnectionPoolAcrossDerivedBuilders() {
        OkHttpClient base = CoreHttpClient.base();
        OkHttpClient derived = CoreHttpClient.newBuilder().followRedirects(true).build();
        assertSame(base.connectionPool(), derived.connectionPool());
        assertSame(base.dispatcher(), derived.dispatcher());
        assertFalse(base.followRedirects());
        assertTrue(derived.followRedirects());
    }

    @Test
    public void reflectHelperCachesClassLookupsIncludingMisses() {
        ClassLoader cl = CoreInfraPerfTest.class.getClassLoader();
        Class<?> hit1 = ReflectHelper.findClassIfExists(DummyTarget.class.getName(), cl);
        Class<?> hit2 = ReflectHelper.findClassIfExists(DummyTarget.class.getName(), cl);
        assertSame(DummyTarget.class, hit1);
        assertSame(hit1, hit2);

        String missing = "com.magiii.televipnext.does.not.Exist_" + System.nanoTime();
        assertNull(ReflectHelper.findClassIfExists(missing, cl));
        assertNull(ReflectHelper.findClassIfExists(missing, cl));
    }

    @Test
    public void mappedReflectCachesParameterizedMethodsAndInvokesCleanly() {
        Method m1 = MappedReflect.resolveMethodInHierarchy(DummyTarget.class, "DummyTarget", "greet", String.class);
        Method m2 = MappedReflect.resolveMethodInHierarchy(DummyTarget.class, "DummyTarget", "greet", String.class);
        assertNotNull(m1);
        assertSame(m1, m2);

        Method miss1 = MappedReflect.resolveMethod(DummyTarget.class, "DummyTarget", "nope", int.class);
        Method miss2 = MappedReflect.resolveMethod(DummyTarget.class, "DummyTarget", "nope", int.class);
        assertNull(miss1);
        assertNull(miss2);

        DummyTarget t = new DummyTarget();
        assertEquals("hi:world", MappedReflect.invoke(t, "DummyTarget", "greet", "world"));
        assertNull(MappedReflect.invoke(t, "DummyTarget", "nonExistentMethod", "x"));
    }

    @Test
    public void translatorAutoLocaleCacheInvalidatesOnDefaultChange() {
        Locale prev = Locale.getDefault();
        try {
            Translator.reloadFromPrefs();
            Locale.setDefault(Locale.US);
            assertEquals("en", Translator.getCurrentLangCode());
            Locale.setDefault(new Locale("vi", "VN"));
            assertEquals("vi", Translator.getCurrentLangCode());
            assertEquals("vi", Translator.getCurrentLocale().getLanguage());
        } finally {
            Locale.setDefault(prev);
            Translator.reloadFromPrefs();
        }
    }
}
