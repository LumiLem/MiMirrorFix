package com.xiaomi.mirror.fix.hook;

import com.xiaomi.mirror.fix.bridge.SystemUIFocusHandler;

import java.lang.reflect.Method;

/**
 * 系统界面 (com.android.systemui) 可选增强统一 Hook 安装器：
 * 监听 MIUISystemUIPlugin 动态加载，接管 FocusNotifUtils.parseFocusParam 与 FocusTemplate.showAppIcon 等，
 * 让跨端焦点通知卡片的右侧小图标位直接渲染同步来的源应用彩色图标，实现与手机端一致的卡片排版。
 */
public final class SystemUIHooks {

    private SystemUIHooks() {
    }

    public static void hook(HookBackend backend, ClassLoader cl) {
        if (backend == null || cl == null) return;
        backend.runOrObserve(
                "SystemUI.focusEnhanced",
                SystemUIFocusHandler::isEnhancedModeEnabled,
                () -> {
                    for (ClassLoader pluginCl : SystemUIFocusHandler.collectLoadedPluginClassLoaders(cl)) {
                        hookPluginClassLoader(backend, pluginCl);
                    }
                    hookPluginFactory(backend, cl);
                    hookDynamicIslandController(backend, cl);
                }
        );
    }

    private static void hookPluginFactory(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> factoryCls = cl.loadClass(SystemUIFocusHandler.CLS_PLUGIN_FACTORY);
            Method createCl = factoryCls.getDeclaredMethod("createClassLoader");
            backend.hookMethod(createCl, MethodHookCallback.after(param -> {
                Object res = param.getResult();
                if (res instanceof ClassLoader
                        && SystemUIFocusHandler.canLoadPluginClasses((ClassLoader) res)) {
                    hookPluginClassLoader(backend, (ClassLoader) res);
                }
            }));
            backend.log("Hooked PluginInstance$PluginFactory.createClassLoader in SystemUI");
        } catch (Throwable t) {
            backend.log("Failed to hook PluginFactory.createClassLoader: " + t.getMessage());
        }
    }

    private static void hookDynamicIslandController(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> ctrlCls = cl.loadClass(SystemUIFocusHandler.CLS_ISLAND_PLUGIN_CONTROLLER);
            int count = 0;
            for (Method m : ctrlCls.getDeclaredMethods()) {
                if (!"onPluginLoaded".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                    continue;
                }
                backend.hookMethod(m, MethodHookCallback.before(param -> {
                    Object plugin = param.getArg(0);
                    if (plugin != null) {
                        ClassLoader pluginCl = plugin.getClass().getClassLoader();
                        if (SystemUIFocusHandler.canLoadPluginClasses(pluginCl)) {
                            hookPluginClassLoader(backend, pluginCl);
                        }
                    }
                }));
                count++;
            }
            backend.log("Hooked DynamicIslandPluginController.onPluginLoaded count=" + count);
        } catch (Throwable t) {
            backend.log("Failed to hook DynamicIslandPluginController: " + t.getMessage());
        }
    }

    private static void hookPluginClassLoader(HookBackend backend, ClassLoader pluginCl) {
        if (!SystemUIFocusHandler.markPluginHooked(pluginCl)) {
            return;
        }
        try {
            Class<?> utilsCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_FOCUS_NOTIF_UTILS);
            Method parseMethod = SystemUIFocusHandler.findParseFocusParamMethod(utilsCls);
            if (parseMethod != null) {
                backend.hookMethod(parseMethod, MethodHookCallback.after(param -> {
                    if (param.getArgs().length >= 2) {
                        SystemUIFocusHandler.handleAfterParseFocusParam(param.getArg(1), param.getResult());
                    }
                }));
                backend.log("Hooked FocusNotifUtils.parseFocusParam in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook FocusNotifUtils.parseFocusParam: " + t.getMessage());
        }

        try {
            Class<?> tplCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_FOCUS_TEMPLATE);
            Method showAppIcon = SystemUIFocusHandler.findShowAppIconMethod(tplCls);
            if (showAppIcon != null) {
                backend.hookMethod(showAppIcon, MethodHookCallback.before(param -> {
                    if (param.getArgs().length >= 3
                            && SystemUIFocusHandler.handleBeforeShowAppIcon(
                            param.getArg(0), param.getArg(1), param.getArg(2))) {
                        param.setResult(null);
                    }
                }));
                backend.log("Hooked FocusTemplate.showAppIcon in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook FocusTemplate.showAppIcon: " + t.getMessage());
        }

        try {
            Class<?> extCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_MODULE_VIEW_HOLDER_EXT);
            Method v3ShowAppIcon = SystemUIFocusHandler.findModuleV3ShowAppIconMethod(extCls);
            if (v3ShowAppIcon != null) {
                backend.hookMethod(v3ShowAppIcon, MethodHookCallback.after(param -> {
                    if (param.getArgs().length >= 4) {
                        SystemUIFocusHandler.handleAfterModuleV3ShowAppIcon(
                                param.getArg(0),
                                param.getArg(1),
                                param.getArg(2),
                                param.getArg(3)
                        );
                    }
                }));
                backend.log("Hooked ModuleViewHolderExtKt.showAppIcon in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook ModuleViewHolderExtKt.showAppIcon: " + t.getMessage());
        }

        try {
            Class<?> islandIconCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_ISLAND_ICON_VIEW_HOLDER);
            Method setAppIcon = SystemUIFocusHandler.findIslandSetAppIconMethod(islandIconCls);
            if (setAppIcon != null) {
                backend.hookMethod(setAppIcon, MethodHookCallback.after(param -> {
                    if (param.getArgs().length >= 1) {
                        SystemUIFocusHandler.handleAfterIslandSetAppIcon(
                                param.getThisObject(),
                                param.getArg(0)
                        );
                    }
                }));
                backend.log("Hooked IslandIconViewHolder.setAppIcon in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook IslandIconViewHolder.setAppIcon: " + t.getMessage());
        }

        hookImProfilePicture(backend, pluginCl, SystemUIFocusHandler.CLS_MODULE_TINY_IM_HOLDER);
        hookImProfilePicture(backend, pluginCl, SystemUIFocusHandler.CLS_MODULE_IM_HOLDER);
    }

    private static void hookImProfilePicture(HookBackend backend, ClassLoader pluginCl, String className) {
        try {
            Class<?> imCls = pluginCl.loadClass(className);
            Method method = SystemUIFocusHandler.findShowProfilePictureMethod(imCls);
            if (method != null) {
                backend.hookMethod(method, MethodHookCallback.after(param -> {
                    if (param.getArgs().length >= 2) {
                        SystemUIFocusHandler.handleAfterShowImProfilePicture(
                                param.getThisObject(),
                                param.getArg(0),
                                param.getArg(1)
                        );
                    }
                }));
                backend.log("Hooked " + className + ".showProfilePicture in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook " + className + ".showProfilePicture: " + t.getMessage());
        }
    }
}
