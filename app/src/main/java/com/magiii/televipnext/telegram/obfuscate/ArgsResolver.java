package com.magiii.televipnext.telegram.obfuscate;

import com.magiii.televipnext.xposed.BaseMethodHook;
import com.magiii.televipnext.telegram.obfuscate.struct.ResolverRegistry;

public class ArgsResolver {

    public static ResolverRegistry resolverRegistry = new ResolverRegistry(ResolverRegistry.getResolverClass());

    public static Class<?>[] resolveObject(String name, Class<?>[] classes) {
        if (resolverRegistry != null) {
            if (resolverRegistry.hasParameter(name)) {
                return resolverRegistry.resolveParameter(name);
            }
        }

        return classes;
    }

    public static Object[] merge(String name, Class<?>[] classes, BaseMethodHook hook) {
        Class<?>[] c = resolveObject(name, classes);
        if (c != null) {
            Object[] result = new Object[c.length + 1];
            System.arraycopy(c, 0, result, 0, c.length);
            result[c.length] = hook;
            return result;
        }
        return null;
    }
}
