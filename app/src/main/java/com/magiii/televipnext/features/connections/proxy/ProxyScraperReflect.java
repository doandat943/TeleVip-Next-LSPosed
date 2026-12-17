package com.magiii.televipnext.features.connections.proxy;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * R8-resilient reflection helpers for {@code ProxyListActivity}, its RecyclerView adapter,
 * item click/long-click listeners, and cell view binders used by {@link ProxyScraper}.
 */
final class ProxyScraperReflect {

    static final class AdapterMethods {
        Method getItemViewType;
        Method getItemId;
        Method isEnabled;
        Method onBindViewHolder;
        Method notifyDataSetChanged;
        Method notifyItemChanged;
    }

    private static final Map<Class<?>, AdapterMethods> ADAPTER_METHOD_CACHE =
            Collections.synchronizedMap(new HashMap<>());

    private ProxyScraperReflect() {}

    static AdapterMethods getOrResolveAdapterMethods(Class<?> adapterCls) {
        AdapterMethods cached = ADAPTER_METHOD_CACHE.get(adapterCls);
        if (cached != null) return cached;
        AdapterMethods resolved = resolveAdapterMethods(adapterCls);
        ADAPTER_METHOD_CACHE.put(adapterCls, resolved);
        return resolved;
    }

    static AdapterMethods getCachedAdapterMethods(Class<?> adapterCls) {
        return adapterCls != null ? ADAPTER_METHOD_CACHE.get(adapterCls) : null;
    }

    static void invokeNotifyDataSetChanged(Object adapter) {
        if (adapter == null) return;
        try {
            AdapterMethods am = getOrResolveAdapterMethods(adapter.getClass());
            if (am.notifyDataSetChanged != null) {
                am.notifyDataSetChanged.invoke(adapter);
            }
        } catch (Throwable ignored) {}
    }

    static Method resolveCreateViewMethod(Class<?> proxyListCls) {
        String mapped = Obfuscate.getMethodName("BaseFragment", "createView");
        if (mapped != null && !mapped.isEmpty()) {
            Method m = ReflectHelper.findMethodExactIfExists(proxyListCls, mapped, Context.class);
            if (m != null && View.class.isAssignableFrom(m.getReturnType())) return m;
        }
        if (!"createView".equals(mapped)) {
            Method m = ReflectHelper.findMethodExactIfExists(proxyListCls, "createView", Context.class);
            if (m != null && View.class.isAssignableFrom(m.getReturnType())) return m;
        }
        // Fallback: single declared non-static (Context) -> View method on ProxyListActivity
        Method single = null;
        for (Method cand : proxyListCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(cand.getModifiers())
                    && View.class.isAssignableFrom(cand.getReturnType())
                    && cand.getParameterTypes().length == 1
                    && cand.getParameterTypes()[0] == Context.class) {
                if (single != null) return null;
                single = cand;
            }
        }
        return single;
    }

    static Method resolveUpdateRowsMethod(Class<?> proxyListCls) {
        String mapped = Obfuscate.getMethodName("ProxyListActivity", "updateRows");
        Method m = ReflectHelper.findMethodExactIfExists(proxyListCls, mapped, boolean.class);
        if (m != null) return m;
        m = ReflectHelper.findMethodExactIfExists(proxyListCls, mapped, boolean.class, boolean.class);
        if (m != null) return m;
        if (!"updateRows".equals(mapped)) {
            m = ReflectHelper.findMethodExactIfExists(proxyListCls, "updateRows", boolean.class);
            if (m != null) return m;
            m = ReflectHelper.findMethodExactIfExists(proxyListCls, "updateRows", boolean.class, boolean.class);
            if (m != null) return m;
        }
        // Fallback: single instance void(boolean) method, then single instance void(boolean, boolean) method
        Method single1 = null;
        boolean ambig1 = false;
        Method single2 = null;
        boolean ambig2 = false;
        for (Method cand : proxyListCls.getDeclaredMethods()) {
            if (Modifier.isStatic(cand.getModifiers()) || cand.getReturnType() != void.class) continue;
            Class<?>[] p = cand.getParameterTypes();
            if (p.length == 1 && p[0] == boolean.class) {
                if (single1 != null) ambig1 = true;
                else single1 = cand;
            } else if (p.length == 2 && p[0] == boolean.class && p[1] == boolean.class) {
                if (single2 != null) ambig2 = true;
                else single2 = cand;
            }
        }
        if (single1 != null && !ambig1) return single1;
        if (single2 != null && !ambig2) return single2;
        return null;
    }

    static List<Field> resolveRowFields(Class<?> proxyListCls) {
        List<Field> out = new ArrayList<>();
        String mapped = Obfuscate.getFieldName("ProxyListActivity", "rowFields");
        if (mapped != null && !mapped.isEmpty() && !"rowFields".equals(mapped)) {
            for (String name : mapped.split(",")) {
                String trimmed = name.trim();
                if (trimmed.isEmpty()) continue;
                Field f = ReflectHelper.findFieldIfExists(proxyListCls, trimmed);
                if (f != null && f.getType() == int.class && !Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
        }
        if (!out.isEmpty()) return out;

        // Unobfuscated client fallback: all non-static int fields named "rowCount" or ending with "Row"
        for (Field f : proxyListCls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) continue;
            String n = f.getName();
            if ("rowCount".equals(n) || n.endsWith("Row")) {
                f.setAccessible(true);
                out.add(f);
            }
        }
        return out;
    }

    static Field resolveNamedIntField(Class<?> cls, String logicalName) {
        Field f = MappedReflect.resolveField(cls, "ProxyListActivity", logicalName);
        return (f != null && f.getType() == int.class) ? f : null;
    }

    static int readProxyAddRow(Object activity, Field proxyAddRowField) {
        if (proxyAddRowField != null) {
            try {
                return proxyAddRowField.getInt(activity);
            } catch (Throwable ignored) {}
        }
        return -1;
    }

    static Object findListView(Object activity) {
        Field f = MappedReflect.resolveField(activity.getClass(), "ProxyListActivity", "listView");
        if (f != null) {
            try {
                Object v = f.get(activity);
                if (v != null) return v;
            } catch (Throwable ignored) {}
        }
        Class<?> rvCls = ReflectHelper.findClassIfExists(
                "androidx.recyclerview.widget.RecyclerView", Utils.classLoader);
        if (rvCls != null) {
            for (Field cand : activity.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(cand.getModifiers())) continue;
                if (rvCls.isAssignableFrom(cand.getType())) {
                    try {
                        cand.setAccessible(true);
                        Object v = cand.get(activity);
                        if (v != null) return v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    static Object findListAdapter(Object activity) {
        Field f = MappedReflect.resolveField(activity.getClass(), "ProxyListActivity", "listAdapter");
        if (f != null) {
            try {
                Object v = f.get(activity);
                if (v != null) return v;
            } catch (Throwable ignored) {}
        }
        for (Field cand : activity.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(cand.getModifiers())) continue;
            Class<?> t = cand.getType();
            if (t.isPrimitive() || t == ArrayList.class || View.class.isAssignableFrom(t)) continue;
            if (hasMethodSignature(t, int.class, int.class) && hasMethodSignature(t, long.class, int.class)) {
                try {
                    cand.setAccessible(true);
                    Object v = cand.get(activity);
                    if (v != null) return v;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static AdapterMethods resolveAdapterMethods(Class<?> adapterCls) {
        AdapterMethods am = new AdapterMethods();
        Class<?> selAdapterCls = adapterCls.getSuperclass();
        Class<?> rvAdapterCls = selAdapterCls != null ? selAdapterCls.getSuperclass() : null;

        am.getItemViewType = findOverrideOfSuper(adapterCls, rvAdapterCls, "getItemViewType", int.class, int.class);
        am.getItemId = findOverrideOfSuper(adapterCls, rvAdapterCls, "getItemId", long.class, int.class);
        if (selAdapterCls != null) {
            for (Method m : selAdapterCls.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 1
                        && !m.getParameterTypes()[0].isPrimitive()) {
                    Method impl = ReflectHelper.findMethodExactIfExists(
                            adapterCls, m.getName(), (Object[]) m.getParameterTypes());
                    if (impl != null) {
                        am.isEnabled = impl;
                        break;
                    }
                }
            }
        }
        Class<?> vhCls = am.isEnabled != null ? am.isEnabled.getParameterTypes()[0] : null;
        if (vhCls != null) {
            am.onBindViewHolder = findOverrideOfSuper(
                    adapterCls, rvAdapterCls, "onBindViewHolder", void.class, vhCls, int.class);
        }
        if (rvAdapterCls != null) {
            am.notifyDataSetChanged = resolveRvAdapterNotifyAll(rvAdapterCls);
            am.notifyItemChanged = resolveRvAdapterNotifyItem(rvAdapterCls);
        }
        if (am.getItemViewType != null) am.getItemViewType.setAccessible(true);
        if (am.getItemId != null) am.getItemId.setAccessible(true);
        if (am.isEnabled != null) am.isEnabled.setAccessible(true);
        if (am.onBindViewHolder != null) am.onBindViewHolder.setAccessible(true);
        if (am.notifyDataSetChanged != null) am.notifyDataSetChanged.setAccessible(true);
        if (am.notifyItemChanged != null) am.notifyItemChanged.setAccessible(true);
        return am;
    }

    static Method resolveRvAdapterNotifyAll(Class<?> rvAdapterCls) {
        if (rvAdapterCls == null) return null;
        String mapped = Obfuscate.getMethodName("RecyclerView$Adapter", "notifyDataSetChanged");
        for (String name : new String[]{mapped, "notifyDataSetChanged"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(rvAdapterCls, name);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                return m;
            }
        }
        return null;
    }

    static Method resolveRvAdapterNotifyItem(Class<?> rvAdapterCls) {
        if (rvAdapterCls == null) return null;
        String mapped = Obfuscate.getMethodName("RecyclerView$Adapter", "notifyItemChanged");
        for (String name : new String[]{mapped, "notifyItemChanged"}) {
            if (name == null || name.isEmpty()) continue;
            Method m = ReflectHelper.findMethodExactIfExists(rvAdapterCls, name, int.class);
            if (m != null && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() == void.class) {
                return m;
            }
        }
        return null;
    }

    private static Method findOverrideOfSuper(
            Class<?> subCls, Class<?> superCls, String preferredName, Class<?> retType, Class<?>... params) {
        Method named = ReflectHelper.findMethodExactIfExists(subCls, preferredName, (Object[]) params);
        if (named != null && named.getReturnType() == retType) return named;

        Class<?> scan = superCls != null ? superCls : subCls;
        for (Method m : scan.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != retType) continue;
            if (!sameParams(m.getParameterTypes(), params)) continue;
            Method impl = ReflectHelper.findMethodExactIfExists(subCls, m.getName(), (Object[]) params);
            if (impl != null && impl.getReturnType() == retType) {
                return impl;
            }
        }
        return null;
    }

    static Field findListenerField(Object listView, Class<?> expectedRet, boolean requireNonNull) {
        for (Class<?> cur = listView.getClass(); cur != null && cur != ViewGroup.class && cur != Object.class; cur = cur.getSuperclass()) {
            for (Field f : cur.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                Class<?> type = f.getType();
                if (!type.isInterface() || !isViewIntListenerInterface(type, expectedRet)) continue;
                try {
                    f.setAccessible(true);
                    if (!requireNonNull || f.get(listView) != null) {
                        return f;
                    }
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    static boolean isViewIntListenerInterface(Class<?> iface, Class<?> expectedRet) {
        Method[] methods = iface.getDeclaredMethods();
        if (methods.length != 1) return false;
        Method m = methods[0];
        if (m.getReturnType() != expectedRet) return false;
        Class<?>[] p = m.getParameterTypes();
        if (p.length != 2) return false;
        return (p[0] == View.class && p[1] == int.class)
                || (p[0] == int.class && p[1] == View.class);
    }

    static Method findSingleArgVoidSetter(Class<?> cls, Class<?> paramType) {
        for (Class<?> cur = cls; cur != null && cur != ViewGroup.class && cur != Object.class; cur = cur.getSuperclass()) {
            for (Method m : cur.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 1 && p[0] == paramType) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    static Object findInstanceFieldByType(Object target, Class<?> fieldType) {
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == fieldType) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(target);
                        if (v != null) return v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    static Integer extractFirstIntArg(Object[] args) {
        for (Object a : args) {
            if (a instanceof Integer) return (Integer) a;
        }
        return null;
    }

    static View extractViewHolderItemView(Object holder) {
        if (holder == null) return null;
        for (Class<?> c = holder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && f.getType() == View.class) {
                    try {
                        f.setAccessible(true);
                        Object v = f.get(holder);
                        if (v instanceof View) return (View) v;
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    static TextView findFirstTextView(View root) {
        if (root instanceof TextView) return (TextView) root;
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                TextView found = findFirstTextView(vg.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    static Method findMethodByParamTypes(Class<?> cls, Class<?>... paramTypes) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
                if (sameParams(m.getParameterTypes(), paramTypes)) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static boolean hasMethodSignature(Class<?> cls, Class<?> retType, Class<?>... params) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == retType
                        && sameParams(m.getParameterTypes(), params)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean sameParams(Class<?>[] a, Class<?>[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) return false;
        }
        return true;
    }
}
