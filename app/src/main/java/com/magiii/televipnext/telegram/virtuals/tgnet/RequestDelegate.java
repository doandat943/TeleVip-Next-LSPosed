package com.magiii.televipnext.telegram.virtuals.tgnet;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;

import java.lang.reflect.Proxy;

public class RequestDelegate {

    public Object requestDelegate;

    public RequestDelegate(Object obj) {
        requestDelegate = obj;
    }

    public void run(Object response, Object error) {
        MappedReflect.invoke(requestDelegate, "RequestDelegate", "run", response, error);
    }

    @FunctionalInterface
    public interface requestDelegate {
        void run(Object response, Object error);
    }

    public static Object run(requestDelegate lambda) {
        if (lambda == null) return null;
        Class<?> requestDelegateClass = ClassLoad.getClass(ClassNames.REQUEST_DELEGATE);
        Class<?> tlObjectCls = ClassLoad.getClass(ClassNames.TL_OBJECT);
        return createProxy(requestDelegateClass, tlObjectCls, lambda);
    }

    static Object createProxy(Class<?> requestDelegateClass, Class<?> tlObjectCls, requestDelegate lambda) {
        if (lambda == null || requestDelegateClass == null || !requestDelegateClass.isInterface()) {
            return null;
        }
        ClassLoader cl = requestDelegateClass.getClassLoader();
        if (cl == null) {
            cl = Utils.classLoader;
        }
        return Proxy.newProxyInstance(
                cl,
                new Class[]{requestDelegateClass},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        String name = method.getName();
                        if ("equals".equals(name)) {
                            return args != null && args.length == 1 && proxy == args[0];
                        }
                        if ("hashCode".equals(name)) {
                            return System.identityHashCode(proxy);
                        }
                        if ("toString".equals(name)) {
                            return "RequestDelegateProxy@" + Integer.toHexString(System.identityHashCode(proxy));
                        }
                        return null;
                    }
                    if (method.getParameterCount() == 2
                            && (tlObjectCls == null || method.getParameterTypes()[0] == tlObjectCls)) {
                        lambda.run(args != null ? args[0] : null, args != null ? args[1] : null);
                    }
                    return null;
                }
        );
    }
}
