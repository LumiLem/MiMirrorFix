package com.xiaomi.mirror.fix.bridge;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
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
 * 与未混淆旧版；覆盖设备互联主页面 (ConnectivityFragment)、手机/解锁平板通知收发页 (ReceiveFragment / SendFragment)，
 * 以及平板/折叠屏通用子页 (GeneralFragment 中跨设备通知与跨屏协同页面)。
 */
public final class MilinkSettingsEntryHelper {

    public static final String PREF_KEY_ENTRY = "mimirrorfix_control_center_entry";
    public static final String FRAG_CONNECTIVITY =
            "com.miui.circulate.world.ui.connectivitysettings.ConnectivityFragment";
    public static final String FRAG_NOTIF_RECEIVE =
            "com.miui.circulate.world.ui.connectivitysettings.Notification.ReceiveFragment";
    public static final String FRAG_NOTIF_SEND =
            "com.miui.circulate.world.ui.connectivitysettings.Notification.SendFragment";
    public static final String FRAG_GENERAL =
            "com.miui.circulate.world.ui.connectivitysettings.GeneralFragment";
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

    private static final EntryTarget GENERAL_SHARE_LAUNCHER = new EntryTarget(
            FRAG_GENERAL,
            BridgeProtocol.TAB_INTERCONNECT,
            "更多设备互联与跨屏管理",
            "打开模块设备互联开关、设备列表与低版本跨屏修复"
    );

    public static final EntryTarget[] ENTRY_TARGETS = new EntryTarget[]{
            new EntryTarget(
                    FRAG_CONNECTIVITY,
                    BridgeProtocol.TAB_INTERCONNECT,
                    "更多设备互联设置",
                    "打开模块设备互联、跨屏协同与通知增强"
            ),
            new EntryTarget(
                    FRAG_NOTIF_RECEIVE,
                    BridgeProtocol.TAB_NOTIFICATION,
                    "管理跨设备通知与增强规则",
                    "配置平板原生接收、全应用转发与超级小爱同步"
            ),
            new EntryTarget(
                    FRAG_NOTIF_SEND,
                    BridgeProtocol.TAB_NOTIFICATION,
                    "管理通知转发与原生增强",
                    "配置应用转发规则与系统通知同步"
            ),
            // GeneralFragment 供平板跨设备通知、跨屏协同等通用页面复用，注入时按 extra_pref_key 精确匹配
            new EntryTarget(
                    FRAG_GENERAL,
                    BridgeProtocol.TAB_NOTIFICATION,
                    "管理跨设备通知与增强规则",
                    "配置超级小爱转发、全应用推送或平板原生接收"
            )
    };

    private MilinkSettingsEntryHelper() {
    }

    private static EntryTarget pickByMode(
            String fragmentClass,
            int tab,
            boolean nativeMode,
            boolean vaMode,
            String nativeTitle,
            String nativeSummary,
            String bothTitle,
            String bothSummary,
            String vaTitle,
            String vaSummary
    ) {
        if (nativeMode && !vaMode) {
            return new EntryTarget(fragmentClass, tab, nativeTitle, nativeSummary);
        }
        if (nativeMode) {
            return new EntryTarget(fragmentClass, tab, bothTitle, bothSummary);
        }
        return new EntryTarget(fragmentClass, tab, vaTitle, vaSummary);
    }

    private static EntryTarget resolveEffectiveTarget(Object fragment, EntryTarget hookedTarget) {
        if (hookedTarget == null) return null;
        boolean vaMode = FeatureConfig.isSolutionVoiceAssistEnabled();
        boolean nativeMode = FeatureConfig.isSolutionNativeEnabled();

        if (FRAG_CONNECTIVITY.equals(hookedTarget.fragmentClass)) {
            return pickByMode(
                    FRAG_CONNECTIVITY,
                    BridgeProtocol.TAB_INTERCONNECT,
                    nativeMode,
                    vaMode,
                    "更多设备互联与原生通知",
                    "打开模块管理设备互联开关、设备列表及小米原生通知",
                    "更多设备互联与通知增强",
                    "打开模块管理设备互联、小米原生通知及超级小爱转发",
                    "更多设备互联与跨屏增强",
                    "打开模块管理设备互联开关、设备列表与超级小爱转发"
            );
        }

        if (FRAG_NOTIF_RECEIVE.equals(hookedTarget.fragmentClass)) {
            return pickByMode(
                    FRAG_NOTIF_RECEIVE,
                    BridgeProtocol.TAB_NOTIFICATION,
                    nativeMode,
                    vaMode,
                    "管理小米原生跨设备通知",
                    "管理已发现设备订阅、全应用通知同步及双向互传",
                    "管理跨设备通知（原生 + 小爱）",
                    "管理小米原生双向接收、全应用转发与超级小爱规则",
                    "管理超级小爱或切换原生方案",
                    "当前采用超级小爱方案；点击配置转发规则或启用原生接收"
            );
        }

        if (FRAG_NOTIF_SEND.equals(hookedTarget.fragmentClass)) {
            return pickByMode(
                    FRAG_NOTIF_SEND,
                    BridgeProtocol.TAB_NOTIFICATION,
                    nativeMode,
                    vaMode,
                    "管理原生跨设备发送增强",
                    "解锁全应用通知同步、亮屏发送限制及订阅设备",
                    "管理通知转发（原生 + 超级小爱）",
                    "同时管理超级小爱转发规则与小米原生全应用/亮屏发送",
                    "管理超级小爱通知转发规则",
                    "配置应用与关键词过滤规则，并同步超级岛样式"
            );
        }

        if (FRAG_GENERAL.equals(hookedTarget.fragmentClass)) {
            String extraKey = readExtraPrefKey(fragment);
            if ("text_pref_key_share_notification".equals(extraKey)) {
                boolean isPad = MilinkNotificationHelper.isPadBuild();
                boolean padUnlocked = FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY);
                String nativeTitle;
                String nativeSummary;
                if (isPad && !padUnlocked) {
                    nativeTitle = "解锁平板原生跨设备通知与接收";
                    nativeSummary = "当前为原生方案：点击开启平板双向接收（解锁后可切为收发双页）";
                } else if (isPad) {
                    nativeTitle = "管理小米原生跨设备通知";
                    nativeSummary = "已开启平板原生通知，强行停止「设备互联」后将切换为收发双标签页";
                } else {
                    nativeTitle = "管理小米原生跨设备通知";
                    nativeSummary = "打开模块管理原生跨设备通知接收、全应用解锁与设备订阅";
                }
                return pickByMode(
                        FRAG_GENERAL,
                        BridgeProtocol.TAB_NOTIFICATION,
                        nativeMode,
                        vaMode,
                        nativeTitle,
                        nativeSummary,
                        "管理跨设备通知（原生 + 小爱）",
                        "支持解锁平板原生双向接收，并保留超级小爱转发与超级岛样式",
                        "管理超级小爱转发与焦点样式",
                        "当前采用超级小爱方案（支持超级岛样式同步）；点击管理或切换原生"
                );
            }
            if ("text_pref_key_share_launcher".equals(extraKey)) {
                return GENERAL_SHARE_LAUNCHER;
            }
            return null;
        }
        return hookedTarget;
    }

    private static String readExtraPrefKey(Object fragment) {
        try {
            Method getArgs = fragment.getClass().getMethod("getArguments");
            Object argsObj = getArgs.invoke(fragment);
            if (argsObj instanceof Bundle) {
                return ((Bundle) argsObj).getString("extra_pref_key");
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void applyPreferenceProps(
            Object pref,
            ClassLoader targetCl,
            Context context,
            String preferredModulePkg,
            EntryTarget effective
    ) {
        invokeSet(pref, "setTitle", CharSequence.class, effective.title);
        invokeSet(
                pref,
                "setSummary",
                CharSequence.class,
                effective.summary != null ? effective.summary : ""
        );
        if (preferredModulePkg != null && !preferredModulePkg.isEmpty()) {
            Intent launchIntent = new Intent();
            launchIntent.setClassName(preferredModulePkg, BridgeProtocol.UI_ACTIVITY_CLASS);
            launchIntent.putExtra(BridgeProtocol.ACTION_EXTRA_INITIAL_TAB, effective.defaultTab);
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            invokeSet(pref, "setIntent", Intent.class, launchIntent);
        }
        attachClickListenerCompat(pref, targetCl, context, preferredModulePkg, effective.defaultTab);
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
            EntryTarget effective = enabled ? resolveEffectiveTarget(fragment, target) : null;
            Object existing = findPreferenceOnFragment(fragment, PREF_KEY_ENTRY);
            if (!enabled || effective == null) {
                if (existing != null) {
                    invokeSet(existing, "setVisible", boolean.class, false);
                }
                return;
            }

            Method getContext = fragment.getClass().getMethod("getContext");
            getContext.setAccessible(true);
            Context context = (Context) getContext.invoke(fragment);
            if (context == null) return;

            ClassLoader targetCl = cl != null ? cl : fragment.getClass().getClassLoader();
            if (existing != null) {
                applyPreferenceProps(existing, targetCl, context, preferredModulePkg, effective);
                invokeSet(existing, "setVisible", boolean.class, true);
                return;
            }

            Method getPrefScreen = fragment.getClass().getMethod("getPreferenceScreen");
            getPrefScreen.setAccessible(true);
            Object prefScreen = getPrefScreen.invoke(fragment);
            if (prefScreen == null) return;

            Object pref = createPreference(context, targetCl);
            if (pref == null) {
                Log.w(TAG, "Failed to instantiate Preference for " + fragment.getClass().getName());
                return;
            }

            invokeSet(pref, "setKey", String.class, PREF_KEY_ENTRY);
            invokeSet(pref, "setOrder", int.class, 9999);
            invokeSet(pref, "setPersistent", boolean.class, false);
            applyPreferenceProps(pref, targetCl, context, preferredModulePkg, effective);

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
