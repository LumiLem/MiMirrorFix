package com.xiaomi.mirror.fix.bridge;

import android.content.Context;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * 在系统“设置 > 设备互联”页面中注入直达 MiMirrorFix Miuix 控制台的入口。
 * 同时兼容手机单页 (ConnectivityFragment)、通知流转页 (SendFragment) 与平板分栏页 (GeneralFragment)。
 */
public final class MilinkSettingsEntryHelper {

    private static final String PREF_KEY_ENTRY = "mimirrorfix_control_center_entry";

    private MilinkSettingsEntryHelper() {
    }

    public static void injectPreferenceEntry(Object fragment, ClassLoader cl, String preferredModulePkg, int defaultTab) {
        if (fragment == null) return;
        try {
            Method getPrefScreen = fragment.getClass().getMethod("getPreferenceScreen");
            getPrefScreen.setAccessible(true);
            Object prefScreen = getPrefScreen.invoke(fragment);
            if (prefScreen == null) return;

            Method findPref = prefScreen.getClass().getMethod("findPreference", CharSequence.class);
            findPref.setAccessible(true);
            if (findPref.invoke(prefScreen, PREF_KEY_ENTRY) != null) {
                return;
            }

            Method getContext = fragment.getClass().getMethod("getContext");
            getContext.setAccessible(true);
            Context context = (Context) getContext.invoke(fragment);
            if (context == null) return;

            if (BridgeProtocol.findInstalledModulePackage(context, preferredModulePkg) == null) {
                return;
            }

            Object pref = createPreference(context, cl);
            if (pref == null) return;

            invokeSet(pref, "setKey", String.class, PREF_KEY_ENTRY);
            invokeSet(pref, "setTitle", CharSequence.class, "跨设备通知与互联控制台");
            invokeSet(pref, "setSummary", CharSequence.class, "超级小爱通知转发规则 · AppFunctions 开关中心");
            invokeSet(pref, "setOrder", int.class, 9999);

            Class<?> clickListenerCls = cl.loadClass("androidx.preference.Preference$OnPreferenceClickListener");
            Object listener = java.lang.reflect.Proxy.newProxyInstance(
                    cl,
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

            Method addPref = null;
            for (Method m : prefScreen.getClass().getMethods()) {
                if ("addPreference".equals(m.getName()) && m.getParameterTypes().length == 1) {
                    addPref = m;
                    break;
                }
            }
            if (addPref != null) {
                addPref.setAccessible(true);
                addPref.invoke(prefScreen, pref);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Object createPreference(Context context, ClassLoader cl) {
        String[] candidates = new String[]{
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
