package com.xiaomi.mirror.fix.bridge;

import android.content.Context;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * 在系统“设置 > 设备互联”页面中注入直达 MiMirrorFix Miuix 控制台的入口。
 * 同时兼容 R8 混淆版 (HyperOS 4 设备互联 18.2+) 与未混淆旧版，
 * 支持 ConnectivityFragment / GeneralFragment / SendFragment / NotificationMoreFragment。
 */
public final class MilinkSettingsEntryHelper {

    public static final String PREF_KEY_ENTRY = "mimirrorfix_control_center_entry";

    private MilinkSettingsEntryHelper() {
    }

    public static void injectPreferenceEntry(
            Object fragment,
            ClassLoader cl,
            String preferredModulePkg,
            int defaultTab,
            boolean enabled
    ) {
        if (fragment == null) return;
        try {
            Object existing = findPreferenceOnFragment(fragment, PREF_KEY_ENTRY);
            if (!enabled) {
                if (existing != null) {
                    invokeSet(existing, "setVisible", boolean.class, false);
                }
                return;
            }
            if (existing != null) {
                invokeSet(existing, "setVisible", boolean.class, true);
                return;
            }

            Method getPrefScreen = fragment.getClass().getMethod("getPreferenceScreen");
            getPrefScreen.setAccessible(true);
            Object prefScreen = getPrefScreen.invoke(fragment);
            if (prefScreen == null) return;

            Method getContext = fragment.getClass().getMethod("getContext");
            getContext.setAccessible(true);
            Context context = (Context) getContext.invoke(fragment);
            if (context == null) return;

            ClassLoader targetCl = cl != null ? cl : fragment.getClass().getClassLoader();
            Object pref = createPreference(context, targetCl);
            if (pref == null) return;

            invokeSet(pref, "setKey", String.class, PREF_KEY_ENTRY);
            invokeSet(pref, "setTitle", CharSequence.class, "跨设备通知与互联控制台");
            invokeSet(pref, "setSummary", CharSequence.class, "MiMirrorFix · 超级小爱通知转发规则 · AppFunctions 开关中心");
            invokeSet(pref, "setOrder", int.class, 9999);
            invokeSet(pref, "setPersistent", boolean.class, false);

            Class<?> clickListenerCls = targetCl.loadClass("androidx.preference.Preference$OnPreferenceClickListener");
            Object listener = java.lang.reflect.Proxy.newProxyInstance(
                    targetCl,
                    new Class<?>[]{clickListenerCls},
                    (proxy, method, args) -> {
                        if ("onPreferenceClick".equals(method.getName())) {
                            BridgeProtocol.launchControlCenter(context, preferredModulePkg, defaultTab);
                            return true;
                        }
                        return false;
                    }
            );
            Method setOnClick = pref.getClass().getMethod("setOnPreferenceClickListener", clickListenerCls);
            setOnClick.setAccessible(true);
            setOnClick.invoke(pref, listener);

            addPreferenceCompat(fragment, prefScreen, pref, targetCl);
        } catch (Throwable ignored) {
        }
    }

    private static Object findPreferenceOnFragment(Object fragment, String key) {
        try {
            Method findPref = fragment.getClass().getMethod("findPreference", CharSequence.class);
            findPref.setAccessible(true);
            return findPref.invoke(fragment, key);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void addPreferenceCompat(Object fragment, Object prefScreen, Object pref, ClassLoader cl) {
        // 1. 优先尝试未混淆标准方法
        try {
            Class<?> basePrefCls = cl.loadClass("androidx.preference.Preference");
            try {
                Method m = prefScreen.getClass().getMethod("addPreference", basePrefCls);
                m.setAccessible(true);
                m.invoke(prefScreen, pref);
                if (findPreferenceOnFragment(fragment, PREF_KEY_ENTRY) != null) return;
            } catch (Throwable ignored) {
            }

            // 2. 兼容 R8 混淆后的 PreferenceGroup.addPreference(Preference): boolean
            //    18.2+ 为 l(Preference):Z；旧版为 k(Preference):Z。
            //    先按常见名字尝试，再遍历所有 public boolean (Preference) 方法并通过 findPreference 确认写入成功。
            List<Method> candidates = new ArrayList<>();
            for (String commonName : new String[]{"l", "k"}) {
                try {
                    Method m = prefScreen.getClass().getMethod(commonName, basePrefCls);
                    if (m.getReturnType() == boolean.class) {
                        candidates.add(m);
                    }
                } catch (Throwable ignored) {
                }
            }
            for (Method m : prefScreen.getClass().getMethods()) {
                if (Modifier.isPublic(m.getModifiers())
                        && m.getReturnType() == boolean.class
                        && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0] == basePrefCls
                        && !candidates.contains(m)) {
                    candidates.add(m);
                }
            }
            for (Method m : candidates) {
                try {
                    m.setAccessible(true);
                    Object res = m.invoke(prefScreen, pref);
                    if (Boolean.TRUE.equals(res) && findPreferenceOnFragment(fragment, PREF_KEY_ENTRY) != null) {
                        return;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static Object createPreference(Context context, ClassLoader cl) {
        String[] candidates = new String[]{
                "miuix.preference.TextPreference",
                "miuix.preference.Preference",
                "androidx.preference.Preference"
        };
        for (String name : candidates) {
            try {
                Class<?> cls = cl.loadClass(name);
                Constructor<?> ctor = cls.getConstructor(Context.class);
                ctor.setAccessible(true);
                return ctor.newInstance(context);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static void invokeSet(Object target, String method, Class<?> argType, Object val) {
        try {
            Method m = target.getClass().getMethod(method, argType);
            m.setAccessible(true);
            m.invoke(target, val);
        } catch (Throwable ignored) {
        }
    }
}
