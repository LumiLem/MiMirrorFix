package com.xiaomi.mirror.fix.hook;

import android.os.Binder;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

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
}
