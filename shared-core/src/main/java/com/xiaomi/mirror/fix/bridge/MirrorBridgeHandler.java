package com.xiaomi.mirror.fix.bridge;

import android.content.ContentProvider;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONObject;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * 运行在 com.xiaomi.mirror (跨屏协同服务) 进程内的轻量自检与兼容桥接服务端，
 * 供 MiMirrorFix 控制台检测挂载状态，并修补平板端通知点击拉起跨屏小窗的限制。
 */
public final class MirrorBridgeHandler {

    private static final String TAG = "MiMirrorFix-Mirror";
    private static final String METHOD_LAUNCH_SINK_BY_NOTIF = "launchAppFromPendingIntentSink";
    private static final String CLS_MIRROR_SINK_CONTROLLER = "com.xiaomi.mirror.sink.c";
    private static final int START_REASON_NOTIFICATION = 17;

    private MirrorBridgeHandler() {
    }

    public static Bundle handleProviderCall(ContentProvider provider, String method, String arg, Bundle extras) {
        if (!BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
            return null;
        }
        Context context = provider != null ? provider.getContext() : null;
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
        ClassLoader cl = provider != null ? provider.getClass().getClassLoader() : null;
        if (cl == null) {
            return null;
        }
        try {
            Class<?> sinkCls = cl.loadClass(CLS_MIRROR_SINK_CONTROLLER);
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
