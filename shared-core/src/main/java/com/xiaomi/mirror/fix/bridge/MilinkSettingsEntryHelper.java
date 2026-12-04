package com.xiaomi.mirror.fix.bridge;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * 在系统“设置 > 设备互联”指定页面中注入直达 MiMirrorFix Miuix 控制台的入口。
 * 同时兼容 R8 混淆版 (HyperOS 4 设备互联 18.2+，PreferenceGroup.addPreference->l, OnPreferenceClickListener->Preference$d)
 * 与未混淆旧版，仅注入设备互联主页面 (ConnectivityFragment) 与同步本机通知页面 (SendFragment)。
 */
public final class MilinkSettingsEntryHelper {

    public static final String PREF_KEY_ENTRY = "mimirrorfix_control_center_entry";
    private static final String TAG = "MiMirrorFix-Entry";

    public static final class EntryTarget {
        public final String fragmentClass;
        public final int defaultTab;
        public final String title;
        public final String summary;

        private EntryTarget(String fragmentClass, int defaultTab, String title, String summary) {
            this.fragmentClass = fragmentClass;
            this.defaultTab = defaultTab;
            this.title = title;
            this.summary = summary;
        }
    }

    public static final EntryTarget[] ENTRY_TARGETS = new EntryTarget[]{
            new EntryTarget(
                    "com.miui.circulate.world.ui.connectivitysettings.ConnectivityFragment",
                    BridgeProtocol.TAB_INTERCONNECT,
                    "更多设备互联设置",
                    "打开模块设备互联管理"
            ),
            new EntryTarget(
                    "com.miui.circulate.world.ui.connectivitysettings.Notification.SendFragment",
                    BridgeProtocol.TAB_NOTIFICATION,
                    "管理超级小爱通知转发规则",
                    null
            )
    };

    private MilinkSettingsEntryHelper() {
    }

    public static void injectPreferenceEntry(
            Object fragment,
            ClassLoader cl,
            String preferredModulePkg,
            EntryTarget target,
            boolean enabled
    ) {
        if (fragment == null || target == null) return;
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
            if (pref == null) {
                Log.w(TAG, "Failed to instantiate Preference for " + fragment.getClass().getName());
                return;
            }

            invokeSet(pref, "setKey", String.class, PREF_KEY_ENTRY);
            invokeSet(pref, "setTitle", CharSequence.class, target.title);
            if (target.summary != null && !target.summary.isEmpty()) {
                invokeSet(pref, "setSummary", CharSequence.class, target.summary);
            }
            invokeSet(pref, "setOrder", int.class, 9999);
            invokeSet(pref, "setPersistent", boolean.class, false);

            if (preferredModulePkg != null && !preferredModulePkg.isEmpty()) {
                Intent launchIntent = new Intent();
                launchIntent.setClassName(preferredModulePkg, BridgeProtocol.UI_ACTIVITY_CLASS);
                launchIntent.putExtra(BridgeProtocol.ACTION_EXTRA_INITIAL_TAB, target.defaultTab);
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                invokeSet(pref, "setIntent", Intent.class, launchIntent);
            }

            attachClickListenerCompat(pref, targetCl, context, preferredModulePkg, target.defaultTab);

            boolean added = addPreferenceCompat(fragment, prefScreen, pref, targetCl);
            Log.i(TAG, "Inject entry into " + fragment.getClass().getSimpleName() + ": " + added);
        } catch (Throwable t) {
            Log.w(TAG, "injectPreferenceEntry error: " + t.getMessage());
        }
    }

    private static void attachClickListenerCompat(
            Object pref,
            ClassLoader targetCl,
            Context context,
            String preferredModulePkg,
            int defaultTab
    ) {
        try {
            Method setOnClickMethod = null;
            for (Method m : pref.getClass().getMethods()) {
                if ("setOnPreferenceClickListener".equals(m.getName())
                        && m.getParameterTypes().length == 1
                        && m.getParameterTypes()[0].isInterface()) {
                    setOnClickMethod = m;
                    break;
                }
            }
            if (setOnClickMethod == null) return;

            Class<?> clickListenerCls = setOnClickMethod.getParameterTypes()[0];
            Object listener = Proxy.newProxyInstance(
                    targetCl,
                    new Class<?>[]{clickListenerCls},
                    (proxy, method, args) -> {
                        String mName = method.getName();
                        if ("equals".equals(mName) && args != null && args.length == 1) {
                            return proxy == args[0];
                        }
                        if ("hashCode".equals(mName)) {
                            return System.identityHashCode(proxy);
                        }
                        if ("toString".equals(mName)) {
                            return "MiMirrorFixClickListener";
                        }
                        // 兼容未混淆 onPreferenceClick(Preference) 与 R8 混淆 p(Preference):Z
                        if (method.getReturnType() == boolean.class && method.getParameterTypes().length == 1) {
                            return BridgeProtocol.launchControlCenter(context, preferredModulePkg, defaultTab);
                        }
                        return false;
                    }
            );
            setOnClickMethod.setAccessible(true);
            setOnClickMethod.invoke(pref, listener);
        } catch (Throwable t) {
            Log.w(TAG, "attachClickListenerCompat failed: " + t.getMessage());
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

    private static boolean addPreferenceCompat(Object fragment, Object prefScreen, Object pref, ClassLoader cl) {
        try {
            Class<?> basePrefCls = cl.loadClass("androidx.preference.Preference");
            try {
                Method m = prefScreen.getClass().getMethod("addPreference", basePrefCls);
                m.setAccessible(true);
                m.invoke(prefScreen, pref);
                if (findPreferenceOnFragment(fragment, PREF_KEY_ENTRY) != null) return true;
            } catch (Throwable ignored) {
            }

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
                        return true;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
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
