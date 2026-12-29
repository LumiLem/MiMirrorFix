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
        backend.runOrObserve(
                "SystemServer.noKillOnProjectionSwitch",
                () -> FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH),
                () -> hookNoKillOnProjectionSwitch(backend, cl)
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
     * 4. 阻止 MiuiEmbeddingWindow 在应用从主屏切入投屏虚拟屏时强杀进程（保留会话不重载）
     * 拦截 com.android.server.wm.MiuiEmbeddingWindowService$InstanceManagerStubImpl.handleDisplaySwitchIfNeeded(ActivityStarter$Request)。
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
                }
            }
            if (hooked == 0) {
                backend.log("handleDisplaySwitchIfNeeded not found on InstanceManagerStubImpl");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook handleDisplaySwitchIfNeeded: " + t.getMessage());
        }
    }
}
