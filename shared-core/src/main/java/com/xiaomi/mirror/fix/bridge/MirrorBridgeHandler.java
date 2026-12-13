package com.xiaomi.mirror.fix.bridge;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.ContentProvider;
import android.content.Context;
import android.hardware.display.VirtualDisplay;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.Display;

import com.xiaomi.mirror.fix.hook.ObfuscatedClassResolver;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;

/**
 * 运行在 com.xiaomi.mirror (跨屏协同服务) 进程内的轻量自检与兼容桥接服务端，
 * 供 MiMirrorFix 控制台检测挂载状态，并修补平板端通知点击拉起跨屏小窗的限制。
 */
public final class MirrorBridgeHandler {

    private static final String TAG = "MiMirrorFix-Mirror";
    private static final String METHOD_LAUNCH_SINK_BY_NOTIF = "launchAppFromPendingIntentSink";
    private static final String METHOD_LAUNCH_MICLAW_PENDING_INTENT = "launchMiClawPendingIntent";
    private static final String METHOD_START_MIRROR_BY_MICLAW = "startRemoteMirrorDisplayByMiclaw";
    private static final String CLS_MIRROR_SINK_CONTROLLER = "com.xiaomi.mirror.sink.c";
    private static final int START_REASON_NOTIFICATION = 17;
    private static final int MODE_BACKGROUND_ACTIVITY_START_ALLOWED = 1;
    private static final long MIRROR_CLICK_RACE_WAIT_MS = 280L;

    private MirrorBridgeHandler() {
    }

    public static Bundle handleProviderCall(ContentProvider provider, String method, String arg, Bundle extras) {
        if (!BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
            return null;
        }
        Context context = provider != null ? provider.getContext() : null;
        ObfuscatedClassResolver.attachContext(context);
        if (!BridgeProtocol.isAuthorizedCaller(context)) {
            return BridgeProtocol.errorBundle("unauthorized caller");
        }
        String action = extras != null ? extras.getString(BridgeProtocol.EXTRA_ACTION, "ping") : "ping";
        if (!"ping".equals(action)) {
            return BridgeProtocol.errorBundle("unknown mirror action: " + action);
        }
        try {
            JSONObject res = new JSONObject();
            res.put("alive", true);
            res.put("packageName", context.getPackageName());
            res.put("pid", android.os.Process.myPid());
            res.put("sdkInt", Build.VERSION.SDK_INT);
            BridgeProtocol.appendHostRuntimeInfo(res);
            return BridgeProtocol.okBundle(res.toString());
        } catch (Throwable t) {
            return BridgeProtocol.errorBundle(t.getMessage());
        }
    }

    /**
     * 在 CallProvider.call 原生分发前拦截处理：
     * 1. 手机端 launchMiClawPendingIntent：当目标应用已在副屏镜像中打开时，原版会直接静默跳过，
     *    此处查出活跃虚拟屏 displayId 并注入 ActivityOptions.setLaunchDisplayId，直达深层页并返回 value=0；
     *    若尚无副屏则按允许后台启动模式发送 PendingIntent 并返回 value=0，避免返回 null 误报失败。
     * 2. 平板端 startRemoteMirrorDisplayByMiclaw：若无小爱侧延迟标记，略微等待手机侧落地深层 Task，减少拉起首页的概率。
     */
    public static Bundle handleBeforeProviderCall(
            ContentProvider provider,
            String method,
            String arg,
            Bundle extras
    ) {
        if (provider != null) {
            ObfuscatedClassResolver.attachContext(provider.getContext());
        }
        if (METHOD_LAUNCH_MICLAW_PENDING_INTENT.equals(method)) {
            return handleLaunchMiClawPendingIntent(provider, extras);
        }
        if (METHOD_START_MIRROR_BY_MICLAW.equals(method) && extras != null
                && MilinkNotificationHelper.isPadBuild()) {
            boolean vaAlreadyDelayed = extras.getBoolean("mmfDelayed", false);
            String pkg = extras.getString("package");
            if (!vaAlreadyDelayed && !TextUtils.isEmpty(pkg)) {
                extras.putBoolean("mmfDelayed", true);
                SystemClock.sleep(MIRROR_CLICK_RACE_WAIT_MS);
            }
        }
        return null;
    }

    private static Bundle handleLaunchMiClawPendingIntent(ContentProvider provider, Bundle extras) {
        if (provider == null || extras == null) return null;
        PendingIntent pendingIntent = extractPendingIntent(extras);
        if (pendingIntent == null) {
            return null;
        }
        String deviceId = extras.getString("deviceId");
        String pkgName = extras.getString("package");
        if (!invokeCallProviderDeviceCheck(provider, deviceId)) {
            return null;
        }

        ClassLoader cl = provider.getClass().getClassLoader();
        int activeSubScreenDisplayId = !TextUtils.isEmpty(pkgName)
                ? findActiveSubScreenDisplayId(cl, pkgName)
                : -1;

        try {
            ActivityOptions options = ActivityOptions.makeBasic();
            if (activeSubScreenDisplayId > 0) {
                options.setLaunchDisplayId(activeSubScreenDisplayId);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                applyAllowBackgroundStart(options);
            }
            Context ctx = provider.getContext();
            if (ctx != null) {
                pendingIntent.send(ctx, 0, null, null, null, null, options.toBundle());
            } else {
                pendingIntent.send();
            }
            Log.i(TAG, "Launched MiClaw PendingIntent pkg=" + pkgName
                    + " targetDisplayId=" + activeSubScreenDisplayId);
            Bundle out = new Bundle();
            out.putInt("value", 0);
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "launchMiClawPendingIntent enhanced send failed, falling back: " + t.getMessage());
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static PendingIntent extractPendingIntent(Bundle extras) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return extras.getParcelable("pendingIntent", PendingIntent.class);
            }
            Object raw = extras.getParcelable("pendingIntent");
            return raw instanceof PendingIntent ? (PendingIntent) raw : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    @SuppressWarnings("deprecation")
    private static void applyAllowBackgroundStart(ActivityOptions options) {
        if (options == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return;
        try {
            options.setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        } catch (Throwable ignored) {
        }
    }

    private static boolean invokeCallProviderDeviceCheck(ContentProvider provider, String deviceId) {
        try {
            for (Method m : provider.getClass().getDeclaredMethods()) {
                if (m.isBridge() || m.isSynthetic()) continue;
                Class<?>[] params = m.getParameterTypes();
                if (!Modifier.isStatic(m.getModifiers())
                        && m.getReturnType() == boolean.class
                        && params.length == 1
                        && params[0] == String.class) {
                    m.setAccessible(true);
                    Object ok = m.invoke(provider, deviceId);
                    return Boolean.TRUE.equals(ok);
                }
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    private static int findActiveSubScreenDisplayId(ClassLoader cl, String pkgName) {
        if (cl == null || TextUtils.isEmpty(pkgName)) return -1;
        try {
            Class<?> mirrorCls = cl.loadClass("com.xiaomi.mirror.Mirror");
            Object mirrorApp = null;
            for (Method gm : mirrorCls.getDeclaredMethods()) {
                if (Modifier.isStatic(gm.getModifiers())
                        && gm.getParameterCount() == 0
                        && gm.getReturnType() == mirrorCls) {
                    gm.setAccessible(true);
                    mirrorApp = gm.invoke(null);
                    if (mirrorApp != null) break;
                }
            }
            if (mirrorApp == null) return -1;

            // 遍历 Mirror 实例中返回 DisplayManagerImpl (Lu3/X) 的无参方法，定位活跃的副屏会话 Map
            for (Method m : mirrorCls.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 0) continue;
                Class<?> ret = m.getReturnType();
                if (ret == void.class || ret.isPrimitive()) continue;
                String retName = ret.getName();
                if (retName.startsWith("android.") || retName.startsWith("java.")) continue;
                m.setAccessible(true);
                Object candidate;
                try {
                    candidate = m.invoke(mirrorApp);
                } catch (Throwable ignored) {
                    continue;
                }
                int displayId = inspectManagerForPackageDisplayId(candidate, pkgName);
                if (displayId > 0) {
                    return displayId;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static int inspectManagerForPackageDisplayId(Object manager, String pkgName) {
        if (manager == null) return -1;
        Class<?> cls = manager.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                if (!Map.class.isAssignableFrom(f.getType())) continue;
                try {
                    f.setAccessible(true);
                    Object mapObj = f.get(manager);
                    if (!(mapObj instanceof Map)) continue;
                    for (Object session : ((Map<?, ?>) mapObj).values()) {
                        int id = extractDisplayIdFromSession(session, pkgName);
                        if (id > 0) {
                            return id;
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            cls = cls.getSuperclass();
        }
        return -1;
    }

    private static int extractDisplayIdFromSession(Object session, String pkgName) {
        if (session == null) return -1;
        boolean matchesPkg = false;
        int displayId = -1;
        Class<?> cls = session.getClass();
        while (cls != null && cls != Object.class) {
            for (Field f : cls.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(session);
                    if (val instanceof VirtualDisplay) {
                        Display d = ((VirtualDisplay) val).getDisplay();
                        if (d != null && d.isValid() && d.getDisplayId() > 0) {
                            displayId = d.getDisplayId();
                        }
                    } else if (val instanceof String && pkgName.equals(val)) {
                        matchesPkg = true;
                    }
                } catch (Throwable ignored) {
                }
            }
            cls = cls.getSuperclass();
        }
        return (matchesPkg && displayId > 0) ? displayId : -1;
    }

    /**
     * HyperOS 4 (18.06.01+) 在 ShareNotificationHelper.launchNotificationSink 中增加了
     * `if (!q0()) return p(-1)` 校验（q0 = !Build.IS_TABLET），导致平板端点击跨设备通知直接返回 -1，
     * 无法调起手机镜像小窗。此处在原生调用返回失败时直接委托 com.xiaomi.mirror.sink.c.L(...) 兜底拉起。
     */
    public static Bundle handleAfterProviderCall(
            ContentProvider provider,
            String method,
            Bundle extras,
            Bundle result
    ) {
        if (!METHOD_LAUNCH_SINK_BY_NOTIF.equals(method) || extras == null) {
            return null;
        }
        if (result != null && result.getInt("value", -1) == 0) {
            return null;
        }
        if (!MilinkNotificationHelper.isPadBuild()
                || !FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            return null;
        }
        String deviceId = extras.getString("deviceId");
        String pkgName = extras.getString("package");
        if (TextUtils.isEmpty(deviceId)) {
            return null;
        }
        if (provider != null) {
            ObfuscatedClassResolver.attachContext(provider.getContext());
        }
        ClassLoader cl = provider != null ? provider.getClass().getClassLoader() : null;
        if (cl == null) {
            return null;
        }
        try {
            Class<?> sinkCls = ObfuscatedClassResolver.resolveClass(
                    cl,
                    BridgeProtocol.MIRROR_PACKAGE,
                    "mirror_sink_controller",
                    new String[]{CLS_MIRROR_SINK_CONTROLLER},
                    name -> name.startsWith("com.xiaomi.mirror.sink.") && !name.contains("$"),
                    cls -> findLaunchSubScreenMethod(cls) != null && hasSinkSingletonMethod(cls)
            );
            if (sinkCls == null) {
                Log.w(TAG, "Mirror sink controller unavailable");
                return null;
            }
            Object sinkInstance = findSinkSingleton(sinkCls);
            Method launchMethod = findLaunchSubScreenMethod(sinkCls);
            if (sinkInstance == null || launchMethod == null) {
                Log.w(TAG, "Mirror sink controller or launch method unavailable");
                return null;
            }
            launchMethod.invoke(sinkInstance, deviceId, START_REASON_NOTIFICATION, pkgName, false, false);
            Bundle out = new Bundle();
            out.putInt("value", 0);
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "Fallback launchAppFromPendingIntentSink failed: " + t.getMessage());
            return null;
        }
    }

    private static boolean hasSinkSingletonMethod(Class<?> sinkCls) {
        for (Method m : sinkCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 0
                    && sinkCls.isAssignableFrom(m.getReturnType())) {
                return true;
            }
        }
        return false;
    }

    private static Object findSinkSingleton(Class<?> sinkCls) throws Exception {
        try {
            Method m = sinkCls.getDeclaredMethod("l");
            if (Modifier.isStatic(m.getModifiers()) && sinkCls.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m.invoke(null);
            }
        } catch (NoSuchMethodException ignored) {
        }
        for (Method m : sinkCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 0
                    && sinkCls.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m.invoke(null);
            }
        }
        return null;
    }

    private static Method findLaunchSubScreenMethod(Class<?> sinkCls) {
        for (Method m : sinkCls.getDeclaredMethods()) {
            Class<?>[] params = m.getParameterTypes();
            if (!Modifier.isStatic(m.getModifiers())
                    && m.getReturnType() == void.class
                    && params.length == 5
                    && params[0] == String.class
                    && params[1] == int.class
                    && params[2] == String.class
                    && params[3] == boolean.class
                    && params[4] == boolean.class) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }
}
