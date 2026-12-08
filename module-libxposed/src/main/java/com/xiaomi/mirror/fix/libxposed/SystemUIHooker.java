package com.xiaomi.mirror.fix.libxposed;

import com.xiaomi.mirror.fix.bridge.SystemUIFocusHandler;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import java.lang.reflect.Method;

/**
 * 系统界面 (com.android.systemui) 可选增强 Hook：
 * 监听 MIUISystemUIPlugin 动态加载，接管 FocusNotifUtils.parseFocusParam 与 FocusTemplate.showAppIcon，
 * 让跨端焦点通知卡片的右侧小图标位直接渲染同步来的源应用彩色图标，实现与手机端一致的卡片排版。
 */
public class SystemUIHooker {

    public static void hook(XposedModule module, ClassLoader cl) {
        for (ClassLoader pluginCl : SystemUIFocusHandler.collectLoadedPluginClassLoaders(cl)) {
            hookPluginClassLoader(module, pluginCl);
        }
        hookPluginFactory(module, cl);
        hookDynamicIslandController(module, cl);
    }

    private static void hookPluginFactory(XposedModule module, ClassLoader cl) {
        try {
            Class<?> factoryCls = cl.loadClass(SystemUIFocusHandler.CLS_PLUGIN_FACTORY);
            Method createCl = factoryCls.getDeclaredMethod("createClassLoader");
            createCl.setAccessible(true);
            module.hook(createCl)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object res = chain.proceed();
                        if (res instanceof ClassLoader
                                && SystemUIFocusHandler.canLoadPluginClasses((ClassLoader) res)) {
                            hookPluginClassLoader(module, (ClassLoader) res);
                        }
                        return res;
                    });
            MainModule.log("Hooked PluginInstance$PluginFactory.createClassLoader in SystemUI");
        } catch (Throwable t) {
            MainModule.log("Failed to hook PluginFactory.createClassLoader: " + t.getMessage());
        }
    }

    private static void hookDynamicIslandController(XposedModule module, ClassLoader cl) {
        try {
            Class<?> ctrlCls = cl.loadClass(SystemUIFocusHandler.CLS_ISLAND_PLUGIN_CONTROLLER);
            int count = 0;
            for (Method m : ctrlCls.getDeclaredMethods()) {
                if (!"onPluginLoaded".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                    continue;
                }
                m.setAccessible(true);
                module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (!chain.getArgs().isEmpty()) {
                                Object plugin = chain.getArg(0);
                                if (plugin != null) {
                                    ClassLoader pluginCl = plugin.getClass().getClassLoader();
                                    if (SystemUIFocusHandler.canLoadPluginClasses(pluginCl)) {
                                        hookPluginClassLoader(module, pluginCl);
                                    }
                                }
                            }
                            return chain.proceed();
                        });
                count++;
            }
            MainModule.log("Hooked DynamicIslandPluginController.onPluginLoaded count=" + count);
        } catch (Throwable t) {
            MainModule.log("Failed to hook DynamicIslandPluginController: " + t.getMessage());
        }
    }

    private static void hookPluginClassLoader(XposedModule module, ClassLoader pluginCl) {
        if (!SystemUIFocusHandler.markPluginHooked(pluginCl)) {
            return;
        }
        try {
            Class<?> utilsCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_FOCUS_NOTIF_UTILS);
            Method parseMethod = SystemUIFocusHandler.findParseFocusParamMethod(utilsCls);
            if (parseMethod != null) {
                module.hook(parseMethod)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            if (chain.getArgs().size() >= 2) {
                                SystemUIFocusHandler.handleAfterParseFocusParam(chain.getArg(1), res);
                            }
                            return res;
                        });
                MainModule.log("Hooked FocusNotifUtils.parseFocusParam in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook FocusNotifUtils.parseFocusParam: " + t.getMessage());
        }

        try {
            Class<?> tplCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_FOCUS_TEMPLATE);
            Method showAppIcon = SystemUIFocusHandler.findShowAppIconMethod(tplCls);
            if (showAppIcon != null) {
                module.hook(showAppIcon)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            if (chain.getArgs().size() >= 3
                                    && SystemUIFocusHandler.handleBeforeShowAppIcon(
                                            chain.getArg(0), chain.getArg(1), chain.getArg(2))) {
                                return null;
                            }
                            return chain.proceed();
                        });
                MainModule.log("Hooked FocusTemplate.showAppIcon in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook FocusTemplate.showAppIcon: " + t.getMessage());
        }

        try {
            Class<?> extCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_MODULE_VIEW_HOLDER_EXT);
            Method v3ShowAppIcon = SystemUIFocusHandler.findModuleV3ShowAppIconMethod(extCls);
            if (v3ShowAppIcon != null) {
                module.hook(v3ShowAppIcon)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            if (chain.getArgs().size() >= 4) {
                                SystemUIFocusHandler.handleAfterModuleV3ShowAppIcon(
                                        chain.getArg(0),
                                        chain.getArg(1),
                                        chain.getArg(2),
                                        chain.getArg(3)
                                );
                            }
                            return res;
                        });
                MainModule.log("Hooked ModuleViewHolderExtKt.showAppIcon in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook ModuleViewHolderExtKt.showAppIcon: " + t.getMessage());
        }

        try {
            Class<?> islandIconCls = pluginCl.loadClass(SystemUIFocusHandler.CLS_ISLAND_ICON_VIEW_HOLDER);
            Method setAppIcon = SystemUIFocusHandler.findIslandSetAppIconMethod(islandIconCls);
            if (setAppIcon != null) {
                module.hook(setAppIcon)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            if (!chain.getArgs().isEmpty()) {
                                SystemUIFocusHandler.handleAfterIslandSetAppIcon(
                                        chain.getThisObject(),
                                        chain.getArg(0)
                                );
                            }
                            return res;
                        });
                MainModule.log("Hooked IslandIconViewHolder.setAppIcon in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook IslandIconViewHolder.setAppIcon: " + t.getMessage());
        }

        hookImProfilePicture(module, pluginCl, SystemUIFocusHandler.CLS_MODULE_TINY_IM_HOLDER);
        hookImProfilePicture(module, pluginCl, SystemUIFocusHandler.CLS_MODULE_IM_HOLDER);
    }

    private static void hookImProfilePicture(XposedModule module, ClassLoader pluginCl, String className) {
        try {
            Class<?> imCls = pluginCl.loadClass(className);
            Method method = SystemUIFocusHandler.findShowProfilePictureMethod(imCls);
            if (method != null) {
                module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(chain -> {
                            Object res = chain.proceed();
                            if (chain.getArgs().size() >= 2) {
                                SystemUIFocusHandler.handleAfterShowImProfilePicture(
                                        chain.getThisObject(),
                                        chain.getArg(0),
                                        chain.getArg(1)
                                );
                            }
                            return res;
                        });
                MainModule.log("Hooked " + className + ".showProfilePicture in MIUISystemUIPlugin");
            }
        } catch (Throwable t) {
            MainModule.log("Failed to hook " + className + ".showProfilePicture: " + t.getMessage());
        }
    }
}
