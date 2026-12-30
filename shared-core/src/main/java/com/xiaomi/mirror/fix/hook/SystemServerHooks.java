package com.xiaomi.mirror.fix.hook;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Bundle;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 系统框架 (android / system_server) 统一 Hook 安装器。
 */
public final class SystemServerHooks {

    private static final AtomicBoolean sEmbeddingImplHooked = new AtomicBoolean(false);
    private static final AtomicBoolean sOrientationImplHooked = new AtomicBoolean(false);
    private static final Set<String> sLoggedSuperClipboardImes =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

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
     * HyperOS 4.0 通过 MiuiEmbeddingWindowServiceLoader.init() 将 /system_ext/framework/miui-embedding-window.jar
     * 动态加载至独立子 ClassLoader，因此需同时：
     * - A. 立即拦截 services.jar 静态桩 MiuiEmbeddingWindowServiceStub.handleDisplaySwitchIfNeeded 并 deoptimize 调用方 ActivityStarter.execute；
     * - B. 监听 MiuiEmbeddingWindowServiceLoader.init() 与 MiuiStubRegistry.loadJar(...) 在子 ClassLoader 就绪后挂载全部实现类 Hook；
     * - C. 兜底挂载 MiuiOrientationImpl.isForceKillAppWhenSwitchDisplay。
     */
    static boolean isEmbeddingWindowJarPath(String path) {
        return path != null && path.contains("miui-embedding-window");
    }

    static boolean shouldSkipForceKillReason(Object reasonObj) {
        if (!(reasonObj instanceof String)) {
            return reasonObj == null;
        }
        String reason = ((String) reasonObj).toLowerCase(Locale.ROOT);
        return reason.contains("projection") || reason.contains("switch");
    }

    private static void hookNoKillOnProjectionSwitch(HookBackend backend, ClassLoader cl) {
        // Layer A: 立即拦截 services.jar 静态桩并 deoptimize ActivityStarter.execute()
        try {
            Class<?> stubCls = cl.loadClass("com.android.server.wm.MiuiEmbeddingWindowServiceStub");
            for (Method m : stubCls.getDeclaredMethods()) {
                if ("handleDisplaySwitchIfNeeded".equals(m.getName())
                        && m.getParameterTypes().length == 1) {
                    backend.hookMethod(m, MethodHookCallback.before(param -> {
                        if (FeatureConfig.isEnabled(FeatureConfig.KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH)) {
                            param.setResult(null);
                        }
                    }));
                    backend.log("Hooked MiuiEmbeddingWindowServiceStub.handleDisplaySwitchIfNeeded (skip)");
                }
            }
        } catch (Throwable t) {
            backend.log("Failed to hook MiuiEmbeddingWindowServiceStub.handleDisplaySwitchIfNeeded: " + t.getMessage());
        }

        try {
            Class<?> starterCls = cl.loadClass("com.android.server.wm.ActivityStarter");
            Method executeMethod = starterCls.getDeclaredMethod("execute");
            boolean deopt = backend.deoptimize(executeMethod);
            backend.log("Deoptimized ActivityStarter.execute: " + deopt);
        } catch (Throwable t) {
            backend.log("Failed to deoptimize ActivityStarter.execute: " + t.getMessage());
        }

        // Layer B: 尝试立即挂载实现类（兼容旧版在 SYSTEMSERVERCLASSPATH 的固件或启动后动态开启）
        boolean hookedNow = hookEmbeddingWindowImpl(backend, cl);
        if (!hookedNow) {
            ClassLoader existingImplCl = resolveInstanceManagerImplClassLoader(cl);
            if (existingImplCl != null && existingImplCl != cl) {
                hookedNow = hookEmbeddingWindowImpl(backend, existingImplCl);
            }
        }

        // 监听动态加载入口：MiuiEmbeddingWindowServiceLoader.init() 与 MiuiStubRegistry.loadJar(...)
        if (!hookedNow) {
            try {
                Class<?> loaderCls = cl.loadClass("com.android.server.wm.MiuiEmbeddingWindowServiceLoader");
                Method initMethod = loaderCls.getDeclaredMethod("init");
                backend.hookMethod(initMethod, MethodHookCallback.after(param -> {
                    ClassLoader implCl = resolveInstanceManagerImplClassLoader(cl);
                    if (implCl != null) {
                        hookEmbeddingWindowImpl(backend, implCl);
                        hookOrientationImpl(backend, implCl);
                    }
                }));
                backend.log("Hooked MiuiEmbeddingWindowServiceLoader.init (deferred jar attach)");
            } catch (Throwable t) {
                backend.log("MiuiEmbeddingWindowServiceLoader.init hook unavailable: " + t.getMessage());
            }

            try {
                Class<?> registryCls = cl.loadClass("com.miui.base.MiuiStubRegistry");
                Method loadJarMethod = registryCls.getDeclaredMethod(
                        "loadJar", String.class, boolean.class, ClassLoader.class);
                backend.hookMethod(loadJarMethod, MethodHookCallback.after(param -> {
                    Object pathObj = param.getArg(0);
                    if (!(pathObj instanceof String) || !isEmbeddingWindowJarPath((String) pathObj)) {
                        return;
                    }
                    Object res = param.getResult();
                    if (res instanceof ClassLoader) {
                        ClassLoader childCl = (ClassLoader) res;
                        backend.log("MiuiStubRegistry loaded embedding window jar: " + pathObj);
                        hookEmbeddingWindowImpl(backend, childCl);
                        hookOrientationImpl(backend, childCl);
                    }
                }));
                backend.log("Hooked MiuiStubRegistry.loadJar (deferred jar attach)");
            } catch (Throwable t) {
                backend.log("MiuiStubRegistry.loadJar hook unavailable: " + t.getMessage());
            }
        }

        // Layer C: MiuiOrientationImpl
        if (!hookOrientationImpl(backend, cl)) {
            ClassLoader oriCl = resolveOrientationImplClassLoader(cl);
            if (oriCl != null && oriCl != cl) {
                hookOrientationImpl(backend, oriCl);
            }
        }
    }

    private static ClassLoader resolveInstanceManagerImplClassLoader(ClassLoader baseCl) {
        try {
            Class<?> stubCls = baseCl.loadClass(
                    "com.android.server.wm.MiuiEmbeddingWindowServiceStub$InstanceManagerStub");
            Method getMethod = stubCls.getDeclaredMethod("get");
            getMethod.setAccessible(true);
            Object impl = getMethod.invoke(null);
            if (impl != null && impl.getClass().getName().contains("InstanceManagerStubImpl")) {
                return impl.getClass().getClassLoader();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static ClassLoader resolveOrientationImplClassLoader(ClassLoader baseCl) {
        try {
            Class<?> stubCls = baseCl.loadClass("com.android.server.wm.MiuiOrientationStub");
            Method getMethod = stubCls.getDeclaredMethod("get");
            getMethod.setAccessible(true);
            Object impl = getMethod.invoke(null);
            if (impl != null && impl.getClass().getName().contains("MiuiOrientationImpl")) {
                return impl.getClass().getClassLoader();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean hookEmbeddingWindowImpl(HookBackend backend, ClassLoader targetCl) {
        if (targetCl == null) return false;
        if (sEmbeddingImplHooked.get()) return true;

        Class<?> stubCls = null;
        Class<?> svcCls = null;
        try {
            stubCls = targetCl.loadClass(
                    "com.android.server.wm.MiuiEmbeddingWindowService$InstanceManagerStubImpl");
        } catch (Throwable ignored) {
        }
        try {
            svcCls = targetCl.loadClass("com.android.server.wm.MiuiEmbeddingWindowService");
        } catch (Throwable ignored) {
        }
        // 仅在目标 ClassLoader 真正存在实现类时才置位，避免启动早期在父 ClassLoader 上误锁死
        if (stubCls == null && svcCls == null) {
            return false;
        }
        if (!sEmbeddingImplHooked.compareAndSet(false, true)) {
            return true;
        }

        if (stubCls != null) {
            try {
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
        }

        if (svcCls != null) {
            try {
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
                            if (shouldSkipForceKillReason(param.getArg(1))) {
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
        }
        return true;
    }

    private static boolean hookOrientationImpl(HookBackend backend, ClassLoader targetCl) {
        if (targetCl == null) return false;
        if (sOrientationImplHooked.get()) return true;
        Class<?> oriCls;
        try {
            oriCls = targetCl.loadClass("com.android.server.wm.MiuiOrientationImpl");
        } catch (Throwable ignored) {
            return false;
        }
        if (!sOrientationImplHooked.compareAndSet(false, true)) {
            return true;
        }
        try {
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
        return true;
    }

    /**
     * 5. 为所有输入法包在 GET_META_DATA 查询时注入 is_support_miui_super_clipboard = true
     * 同时挂载 IPackageManagerBase.getApplicationInfo、ComputerEngine.getApplicationInfo 与
     * ComputerEngine.getApplicationInfoInternal 并执行 deoptimize，绕过 ART AOT 内联；
     * 仅使用 Computer 快照的 getPackage() 无锁内存读取，不持有 ImfLock、不触发 IPC，并始终克隆返回对象。
     */
    private static void hookUnlockSuperClipboardMetaData(HookBackend backend, ClassLoader cl) {
        Method cachedGetServices = resolveFirstMethodOrNull(
                cl,
                new String[]{
                        "com.android.server.pm.pkg.AndroidPackage",
                        "com.android.server.pm.parsing.pkg.AndroidPackage"
                },
                "getServices"
        );
        Method cachedGetPermission = resolveFirstMethodOrNull(
                cl,
                new String[]{
                        "com.android.internal.pm.pkg.component.ParsedService",
                        "com.android.server.pm.pkg.component.ParsedService"
                },
                "getPermission"
        );

        final Method[] dynamicGetServices = new Method[]{cachedGetServices};
        final Method[] dynamicGetPermission = new Method[]{cachedGetPermission};

        // 入口 1: IPackageManagerBase.getApplicationInfo(String, long, int)（Binder IPC 入口，不会被内联）
        try {
            Class<?> ipmBaseCls = cl.loadClass("com.android.server.pm.IPackageManagerBase");
            Method ipmGetAppInfo = ipmBaseCls.getDeclaredMethod(
                    "getApplicationInfo", String.class, long.class, int.class);
            Method snapshotMethod = ipmBaseCls.getDeclaredMethod("snapshot");
            snapshotMethod.setAccessible(true);
            final Method[] dynamicGetPackage = new Method[]{
                    resolveFirstMethodOrNull(
                            cl,
                            new String[]{
                                    "com.android.server.pm.Computer",
                                    "com.android.server.pm.ComputerEngine"
                            },
                            "getPackage",
                            String.class
                    )
            };

            backend.hookMethod(ipmGetAppInfo, MethodHookCallback.after(param -> {
                if (!shouldInspectSuperClipboardResult(param)) {
                    return;
                }
                Object ipmBase = param.getThisObject();
                if (ipmBase == null) {
                    return;
                }
                try {
                    Object computer = snapshotMethod.invoke(ipmBase);
                    if (computer == null) {
                        return;
                    }
                    Method getPkg = dynamicGetPackage[0];
                    if (getPkg == null) {
                        getPkg = computer.getClass().getMethod("getPackage", String.class);
                        getPkg.setAccessible(true);
                        dynamicGetPackage[0] = getPkg;
                    }
                    maybeInjectSuperClipboardMetaData(
                            backend, computer, getPkg, dynamicGetServices, dynamicGetPermission, param);
                } catch (Throwable ignored) {
                }
            }));
            boolean deopt = backend.deoptimize(ipmGetAppInfo);
            backend.log("Hooked IPackageManagerBase.getApplicationInfo (unlock super clipboard, deopt=" + deopt + ")");
        } catch (Throwable t) {
            backend.log("Failed to hook IPackageManagerBase.getApplicationInfo: " + t.getMessage());
        }

        // 入口 2 & 3: ComputerEngine.getApplicationInfo & ComputerEngine.getApplicationInfoInternal
        try {
            Class<?> computerEngineCls = cl.loadClass("com.android.server.pm.ComputerEngine");
            Method getPackageMethod = computerEngineCls.getDeclaredMethod("getPackage", String.class);
            getPackageMethod.setAccessible(true);

            MethodHookCallback computerAfterCallback = MethodHookCallback.after(param -> {
                if (!shouldInspectSuperClipboardResult(param)) {
                    return;
                }
                maybeInjectSuperClipboardMetaData(
                        backend, param.getThisObject(), getPackageMethod, dynamicGetServices, dynamicGetPermission, param);
            });

            int hookedCount = 0;
            try {
                Method getAppInfo = computerEngineCls.getDeclaredMethod(
                        "getApplicationInfo", String.class, long.class, int.class);
                backend.hookMethod(getAppInfo, computerAfterCallback);
                boolean deopt = backend.deoptimize(getAppInfo);
                backend.log("Hooked ComputerEngine.getApplicationInfo (unlock super clipboard, deopt=" + deopt + ")");
                hookedCount++;
            } catch (Throwable t) {
                backend.log("Failed to hook ComputerEngine.getApplicationInfo: " + t.getMessage());
            }

            try {
                Method getAppInfoInternal = computerEngineCls.getDeclaredMethod(
                        "getApplicationInfoInternal", String.class, long.class, int.class, int.class);
                backend.hookMethod(getAppInfoInternal, computerAfterCallback);
                boolean deopt = backend.deoptimize(getAppInfoInternal);
                backend.log("Hooked ComputerEngine.getApplicationInfoInternal (unlock super clipboard, deopt=" + deopt + ")");
                hookedCount++;
            } catch (Throwable t) {
                backend.log("Failed to hook ComputerEngine.getApplicationInfoInternal: " + t.getMessage());
            }

            if (hookedCount == 0) {
                backend.log("No ComputerEngine getApplicationInfo methods hooked");
            }
        } catch (Throwable t) {
            backend.log("Failed to hook ComputerEngine for super clipboard metadata: " + t.getMessage());
        }
    }

    private static boolean shouldInspectSuperClipboardResult(HookParam param) {
        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_SUPER_CLIPBOARD)) {
            return false;
        }
        Object flagsObj = param.getArg(1);
        if (!(flagsObj instanceof Number)) {
            return false;
        }
        long flags = ((Number) flagsObj).longValue();
        if ((flags & PackageManager.GET_META_DATA) == 0L) {
            return false;
        }
        Object res = param.getResult();
        if (!(res instanceof ApplicationInfo)) {
            return false;
        }
        ApplicationInfo orig = (ApplicationInfo) res;
        // 仅在输入法进程查询自身 ApplicationInfo 时注入元数据，
        // 防止 com.milink.crossdeviceservice 的 AppHelper.isAvailableApplication 误放行后台偷读
        if (Binder.getCallingUid() != orig.uid) {
            return false;
        }
        if (orig.metaData != null && orig.metaData.getBoolean("is_support_miui_super_clipboard", false)) {
            return false;
        }
        Object pkgObjArg = param.getArg(0);
        return pkgObjArg instanceof String && !((String) pkgObjArg).isEmpty();
    }

    private static void maybeInjectSuperClipboardMetaData(
            HookBackend backend,
            Object computerObj,
            Method getPackageMethod,
            Method[] dynamicGetServices,
            Method[] dynamicGetPermission,
            HookParam param
    ) {
        ApplicationInfo orig = (ApplicationInfo) param.getResult();
        String pkgName = (String) param.getArg(0);
        try {
            Object androidPkg = getPackageMethod.invoke(computerObj, pkgName);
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
                    if (sLoggedSuperClipboardImes.add(pkgName)) {
                        backend.log("Injected is_support_miui_super_clipboard for IME: " + pkgName);
                    }
                    return;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static Method resolveFirstMethodOrNull(
            ClassLoader cl, String[] classNames, String methodName, Class<?>... params) {
        for (String clsName : classNames) {
            try {
                Class<?> cls = cl.loadClass(clsName);
                Method m = cls.getMethod(methodName, params);
                m.setAccessible(true);
                return m;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    static ApplicationInfo cloneWithSuperClipboardMetaData(ApplicationInfo orig) {
        ApplicationInfo copy = new ApplicationInfo(orig);
        Bundle meta = orig.metaData != null ? new Bundle(orig.metaData) : new Bundle();
        meta.putBoolean("is_support_miui_super_clipboard", true);
        copy.metaData = meta;
        return copy;
    }
}
