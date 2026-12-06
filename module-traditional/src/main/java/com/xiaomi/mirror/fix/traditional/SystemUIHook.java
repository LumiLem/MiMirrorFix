package com.xiaomi.mirror.fix.traditional;

import com.xiaomi.mirror.fix.bridge.SystemUIFocusHandler;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import java.lang.reflect.Method;

/**
 * 传统 Xposed API：系统界面 (com.android.systemui) 可选增强 Hook。
 */
public class SystemUIHook {

    private static final String TAG = "[MiMirrorFix-Trad] ";

    public static void hook(ClassLoader cl) {
        for (ClassLoader pluginCl : SystemUIFocusHandler.collectLoadedPluginClassLoaders(cl)) {
            hookPluginClassLoader(pluginCl);
        }
        hookPluginFactory(cl);
        hookDynamicIslandController(cl);
    }

    private static void hookPluginFactory(ClassLoader cl) {
        try {
            Class<?> factoryCls = XposedHelpers.findClass(SystemUIFocusHandler.CLS_PLUGIN_FACTORY, cl);
            Method createCl = factoryCls.getDeclaredMethod("createClassLoader");
            createCl.setAccessible(true);
            XposedBridge.hookMethod(createCl, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object res = param.getResult();
                    if (res instanceof ClassLoader
                            && SystemUIFocusHandler.canLoadPluginClasses((ClassLoader) res)) {
                        hookPluginClassLoader((ClassLoader) res);
                    }
                }
            });
            XposedBridge.log(TAG + "Hooked PluginInstance$PluginFactory.createClassLoader in SystemUI");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook PluginFactory.createClassLoader: " + t.getMessage());
        }
    }

    private static void hookDynamicIslandController(ClassLoader cl) {
        try {
            Class<?> ctrlCls = XposedHelpers.findClass(SystemUIFocusHandler.CLS_ISLAND_PLUGIN_CONTROLLER, cl);
            int count = 0;
            for (Method m : ctrlCls.getDeclaredMethods()) {
                if (!"onPluginLoaded".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                    continue;
                }
                m.setAccessible(true);
                XposedBridge.hookMethod(m, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length > 0 && param.args[0] != null) {
                            ClassLoader pluginCl = param.args[0].getClass().getClassLoader();
                            if (SystemUIFocusHandler.canLoadPluginClasses(pluginCl)) {
                                hookPluginClassLoader(pluginCl);
                            }
                        }
                    }
                });
                count++;
            }
            XposedBridge.log(TAG + "Hooked DynamicIslandPluginController.onPluginLoaded count=" + count);
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook DynamicIslandPluginController: " + t.getMessage());
        }
    }

    private static void hookPluginClassLoader(ClassLoader pluginCl) {
        if (!SystemUIFocusHandler.markPluginHooked(pluginCl)) {
            return;
        }
        try {
            Class<?> utilsCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_FOCUS_NOTIF_UTILS);
            Method parseMethod = SystemUIFocusHandler.findParseFocusParamMethod(utilsCls);
            if (parseMethod != null) {
                XposedBridge.hookMethod(parseMethod, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length >= 2) {
                            SystemUIFocusHandler.handleAfterParseFocusParam(param.args[1], param.getResult());
                        }
                    }
                });
                XposedBridge.log(TAG + "Hooked FocusNotifUtils.parseFocusParam in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook FocusNotifUtils.parseFocusParam: " + t.getMessage());
        }

        try {
            Class<?> tplCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_FOCUS_TEMPLATE);
            Method showAppIcon = SystemUIFocusHandler.findShowAppIconMethod(tplCls);
            if (showAppIcon != null) {
                XposedBridge.hookMethod(showAppIcon, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args != null && param.args.length >= 3
                                && SystemUIFocusHandler.handleBeforeShowAppIcon(
                                        param.args[0], param.args[1], param.args[2])) {
                            param.setResult(null);
                        }
                    }
                });
                XposedBridge.log(TAG + "Hooked FocusTemplate.showAppIcon in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook FocusTemplate.showAppIcon: " + t.getMessage());
        }
    }
}
