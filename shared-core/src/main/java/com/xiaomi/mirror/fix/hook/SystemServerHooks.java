package com.xiaomi.mirror.fix.hook;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Bundle;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

/**
 * 系统框架 (android / system_server) 统一 Hook 安装器。
 */
public final class SystemServerHooks {

    private SystemServerHooks() {
    }

    public static void hook(HookBackend backend, ClassLoader cl) {
        if (backend == null || cl == null) return;
        backend.runOrObserve(
                "SystemServer.taskUnlock",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK),
                () -> {
                    hookMoveRootTaskToDisplay(backend, cl);
                    hookEnforceTaskPermission(backend, cl);
                    hookIsCallerAllowedToLaunchOnDisplay(backend, cl);
                }
        );
        backend.runOrObserve(
                "SystemServer.noKillOnProjectionSwitch",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH),
                () -> hookNoKillOnProjectionSwitch(backend, cl)
        );
        backend.runOrObserve(
                "SystemServer.unlockSuperClipboard",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD),
                () -> hookUnlockSuperClipboardMetaData(backend, cl)
        );
    }

    /**
     * 1. 接管 ActivityTaskManagerService.moveRootTaskToDisplay(int taskId, int displayId)
     * 系统默认检查 INTERNAL_SYSTEM_WINDOW 特权权限。
     * 将当前调用转为系统自身身份 (Binder.clearCallingIdentity)，
     * 调用 mRootWindowContainer.moveRootTaskToDisplay 将 Task 安全转移入虚拟屏幕。
     */
    private static void hookMoveRootTaskToDisplay(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> atmsClass = cl.loadClass("com.android.server.wm.ActivityTaskManagerService");
            Method moveMethod = atmsClass.getDeclaredMethod("moveRootTaskToDisplay", int.class, int.class);

            Field globalLockField = atmsClass.getDeclaredField("mGlobalLock");
            globalLockField.setAccessible(true);

            Field rwcField = atmsClass.getDeclaredField("mRootWindowContainer");
            rwcField.setAccessible(true);

            backend.hookMethod(moveMethod, MethodHookCallback.before(param -> {
                if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK)) {
                    return;
                }
                int taskId = (Integer) param.getArg(0);
                int displayId = (Integer) param.getArg(1);

                Object atms = param.getThisObject();
                Object globalLock = globalLockField.get(atms);
                Object rootWindowContainer = rwcField.get(atms);

                Method rwcMoveMethod = rootWindowContainer.getClass().getDeclaredMethod(
                        "moveRootTaskToDisplay", int.class, int.class, boolean.class
                );
                rwcMoveMethod.setAccessible(true);

                long origId = Binder.clearCallingIdentity();
                try {
                    synchronized (globalLock) {
                        rwcMoveMethod.invoke(rootWindowContainer, taskId, displayId, true);
                    }
                    backend.log("Successfully moved taskId " + taskId + " to display " + displayId);
                } finally {
                    Binder.restoreCallingIdentity(origId);
                }
                param.setResult(null);
            }));

            backend.log("Hooked ActivityTaskManagerService.moveRootTaskToDisplay successfully.");
        } catch (Throwable t) {
            backend.log("Failed to hook ActivityTaskManagerService.moveRootTaskToDisplay: " + t.getMessage());
        }
    }

    /**
     * 2. 绕过 getAllRootTaskInfos 等查询任务方法对 MANAGE_ACTIVITY_TASKS 权限的要求
     * 拦截 ActivityTaskManagerService.enforceTaskPermission(String)，直接返回 null 阻止抛出 SecurityException。
     */
    private static void hookEnforceTaskPermission(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> atmsClass = cl.loadClass("com.android.server.wm.ActivityTaskManagerService");
            Method enforceMethod = atmsClass.getDeclaredMethod("enforceTaskPermission", String.class);

            backend.hookMethod(enforceMethod, MethodHookCallback.before(param -> {
                if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK)) {
                    param.setResult(null);
                }
            }));

            backend.log("Hooked ActivityTaskManagerService.enforceTaskPermission successfully.");
        } catch (Throwable t) {
            backend.log("Failed to hook enforceTaskPermission: " + t.getMessage());
        }
    }

    /**
     * 3. 解决在虚拟屏幕 (VirtualDisplay) 上拉起 Activity 时的 INTERNAL_SYSTEM_WINDOW 权限检查拦截
     * 拦截 ActivityTaskSupervisor.isCallerAllowedToLaunchOnDisplay(...)，直接返回 true 放行。
     */
    private static void hookIsCallerAllowedToLaunchOnDisplay(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> atsClass = cl.loadClass("com.android.server.wm.ActivityTaskSupervisor");
            for (Method m : atsClass.getDeclaredMethods()) {
                if ("isCallerAllowedToLaunchOnDisplay".equals(m.getName()) && m.getReturnType() == boolean.class) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_SYSTEM_SERVER_TASK)) {
                            param.setResult(true);
                        }
                    }));
                    backend.log("Hooked ActivityTaskSupervisor." + m.getName() + " -> true");
                }
            }
        } catch (Throwable t) {
            backend.log("Failed to hook isCallerAllowedToLaunchOnDisplay: " + t.getMessage());
        }
    }

    /**
     * 4. 阻止 MiuiEmbeddingWindow 在应用从主屏切入/切出投屏虚拟屏时强杀进程或强制重建（保留会话不重载）
     * 覆盖 HyperOS 4.0 的全部 6 条强杀/重建路径：
     * - InstanceManagerStubImpl.handleDisplaySwitchIfNeeded(ActivityStarter$Request)
     * - InstanceManagerStubImpl.isForceKillWhenSwitchDisplay(String)
     * - MiuiEmbeddingWindowService.isForceKillWhenSwitch(String)
     * - MiuiEmbeddingWindowService.killTaskProcessesIfNeeded(Task)
     * - MiuiEmbeddingWindowService.forceKillAPP(String, String)
     * - MiuiEmbeddingWindowService.isForceRelaunchActivity(ActivityRecord)
     * - MiuiOrientationImpl.isForceKillAppWhenSwitchDisplay(int, int, boolean, String)
     */
    private static void hookNoKillOnProjectionSwitch(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> stubCls = cl.loadClass(
                    "com.android.server.wm.MiuiEmbeddingWindowService$InstanceManagerStubImpl");
            int hooked = 0;
            for (Method m : stubCls.getDeclaredMethods()) {
                if ("handleDisplaySwitchIfNeeded".equals(m.getName())
                        && m.getParameterTypes().length == 1) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            param.setResult(null);
                        }
                    }));
                    backend.log("Hooked InstanceManagerStubImpl." + m.getName() + " (no-kill on projection switch)");
                    hooked++;
                } else if ("isForceKillWhenSwitchDisplay".equals(m.getName())
                        && m.getParameterTypes().length == 1
                        && m.getReturnType() == boolean.class) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            param.setResult(false);
                        }
                    }));
                    backend.log("Hooked InstanceManagerStubImpl." + m.getName() + " -> false");
                    hooked++;
                }
            }
            if (hooked == 0) {
                backend.log("No InstanceManagerStubImpl switch-kill methods found");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook InstanceManagerStubImpl no-kill methods: " + t.getMessage());
        }

        try {
            Class<?> svcCls = cl.loadClass("com.android.server.wm.MiuiEmbeddingWindowService");
            for (Method m : svcCls.getDeclaredMethods()) {
                String name = m.getName();
                int paramCount = m.getParameterTypes().length;
                if ("isForceKillWhenSwitch".equals(name)
                        && paramCount == 1
                        && m.getReturnType() == boolean.class) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            param.setResult(false);
                        }
                    }));
                    backend.log("Hooked MiuiEmbeddingWindowService.isForceKillWhenSwitch -> false");
                } else if ("killTaskProcessesIfNeeded".equals(name) && paramCount == 1) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            param.setResult(null);
                        }
                    }));
                    backend.log("Hooked MiuiEmbeddingWindowService.killTaskProcessesIfNeeded -> skip");
                } else if ("forceKillAPP".equals(name) && paramCount == 2) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            return;
                        }
                        Object reasonObj = param.getArg(1);
                        String reason = reasonObj instanceof String ? ((String) reasonObj).toLowerCase(Locale.ROOT) : null;
                        if (reason == null || reason.contains("projection") || reason.contains("switch")) {
                            param.setResult(null);
                        }
                    }));
                    backend.log("Hooked MiuiEmbeddingWindowService.forceKillAPP (skip projection/switch reasons)");
                } else if ("isForceRelaunchActivity".equals(name)
                        && paramCount == 1
                        && m.getReturnType() == boolean.class) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            param.setResult(false);
                        }
                    }));
                    backend.log("Hooked MiuiEmbeddingWindowService.isForceRelaunchActivity -> false");
                }
            }
        } catch (Throwable t) {
            backend.log("Failed to hook MiuiEmbeddingWindowService no-kill methods: " + t.getMessage());
        }

        try {
            Class<?> oriCls = cl.loadClass("com.android.server.wm.MiuiOrientationImpl");
            for (Method m : oriCls.getDeclaredMethods()) {
                if ("isForceKillAppWhenSwitchDisplay".equals(m.getName())
                        && m.getParameterTypes().length == 4
                        && m.getReturnType() == boolean.class) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            param.setResult(false);
                        }
                    }));
                    backend.log("Hooked MiuiOrientationImpl.isForceKillAppWhenSwitchDisplay -> false");
                }
            }
        } catch (Throwable t) {
            backend.log("Failed to hook MiuiOrientationImpl.isForceKillAppWhenSwitchDisplay: " + t.getMessage());
        }
    }

    /**
     * 5. 为所有输入法包在 GET_META_DATA 查询时注入 is_support_miui_super_clipboard = true
     * 仅使用 ComputerEngine 当前快照的 getPackage() 无锁内存读取，不持有 ImfLock、不触发 IPC，并始终克隆返回对象。
     */
    private static void hookUnlockSuperClipboardMetaData(HookBackend backend, ClassLoader cl) {
        try {
            Class<?> computerEngineCls = cl.loadClass("com.android.server.pm.ComputerEngine");
            Method targetMethod;
            try {
                targetMethod = computerEngineCls.getDeclaredMethod(
                        "getApplicationInfoInternal",
                        String.class, long.class, int.class, int.class
                );
            } catch (NoSuchMethodException ignored) {
                targetMethod = computerEngineCls.getDeclaredMethod(
                        "getApplicationInfo",
                        String.class, long.class, int.class
                );
            }
            Method getPackageMethod = computerEngineCls.getDeclaredMethod("getPackage", String.class);
            getPackageMethod.setAccessible(true);

            Method cachedGetServices = resolveMethodOrNull(
                    cl, "com.android.server.pm.parsing.pkg.AndroidPackage", "getServices");
            Method cachedGetPermission = resolveMethodOrNull(
                    cl, "com.android.server.pm.pkg.component.ParsedService", "getPermission");

            final Method[] dynamicGetServices = new Method[]{cachedGetServices};
            final Method[] dynamicGetPermission = new Method[]{cachedGetPermission};

            backend.hookMethod(targetMethod, MethodHookCallback.after(param -> {
                if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)) {
                    return;
                }
                Object flagsObj = param.getArg(1);
                if (!(flagsObj instanceof Number)) {
                    return;
                }
                long flags = ((Number) flagsObj).longValue();
                if ((flags & PackageManager.GET_META_DATA) == 0L) {
                    return;
                }
                Object res = param.getResult();
                if (!(res instanceof ApplicationInfo)) {
                    return;
                }
                ApplicationInfo orig = (ApplicationInfo) res;
                // 仅在输入法进程查询自身 ApplicationInfo 时注入元数据，
                // 防止 com.milink.crossdeviceservice 的 AppHelper.isAvailableApplication 误放行后台偷读
                if (Binder.getCallingUid() != orig.uid) {
                    return;
                }
                if (orig.metaData != null && orig.metaData.getBoolean("is_support_miui_super_clipboard", false)) {
                    return;
                }
                Object pkgObjArg = param.getArg(0);
                if (!(pkgObjArg instanceof String)) {
                    return;
                }
                String pkgName = (String) pkgObjArg;
                if (pkgName.isEmpty()) {
                    return;
                }
                try {
                    Object androidPkg = getPackageMethod.invoke(param.getThisObject(), pkgName);
                    if (androidPkg == null) {
                        return;
                    }
                    Method getServices = dynamicGetServices[0];
                    if (getServices == null) {
                        getServices = androidPkg.getClass().getMethod("getServices");
                        getServices.setAccessible(true);
                        dynamicGetServices[0] = getServices;
                    }
                    Object servicesObj = getServices.invoke(androidPkg);
                    if (!(servicesObj instanceof List<?>)) {
                        return;
                    }
                    for (Object svc : (List<?>) servicesObj) {
                        if (svc == null) continue;
                        Method getPerm = dynamicGetPermission[0];
                        if (getPerm == null) {
                            getPerm = svc.getClass().getMethod("getPermission");
                            getPerm.setAccessible(true);
                            dynamicGetPermission[0] = getPerm;
                        }
                        Object perm = getPerm.invoke(svc);
                        if ("android.permission.BIND_INPUT_METHOD".equals(perm)) {
                            param.setResult(cloneWithSuperClipboardMetaData(orig));
                            return;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }));
            backend.log("Hooked ComputerEngine." + targetMethod.getName() + " (unlock super clipboard metadata)");
        } catch (Throwable t) {
            backend.log("Failed to hook ComputerEngine for super clipboard metadata: " + t.getMessage());
        }
    }

    private static Method resolveMethodOrNull(ClassLoader cl, String className, String methodName) {
        try {
            Class<?> cls = cl.loadClass(className);
            Method m = cls.getMethod(methodName);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static ApplicationInfo cloneWithSuperClipboardMetaData(ApplicationInfo orig) {
        ApplicationInfo copy = new ApplicationInfo(orig);
        Bundle meta = orig.metaData != null ? new Bundle(orig.metaData) : new Bundle();
        meta.putBoolean("is_support_miui_super_clipboard", true);
        copy.metaData = meta;
        return copy;
    }
}
