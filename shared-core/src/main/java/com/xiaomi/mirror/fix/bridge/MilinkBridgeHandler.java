package com.xiaomi.mirror.fix.bridge;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.ContentProvider;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * 运行在 com.milink.service 进程内的桥接服务端：
 * 直接驱动 ConnectivitySettingManager / MilinkCastSettingManager / MilinkDesktopDeviceManager /
 * MilinkUnlockManager / MilinkDesktopPositionManager / DeviceControlHandler / ScreenMediaHandler / TvControlHandler，
 * 以及 Settings.Secure 与允许设备管理接口。
 */
public final class MilinkBridgeHandler {

    private static final String[] CONNECTIVITY_TARGETS = new String[]{
            "connection_service",
            "share_notification",
            "share_launcher",
            "share_clipboard",
            "share_camera",
            "relay_app",
            "corp_phone",
            "corp_network",
            "corp_network_auto_share",
            "share_file"
    };

    private static final String[][] SECURE_KEY_PAIRS = new String[][]{
            {"connection_service", "pref_key_connectivity_service_state"},
            {"share_notification", "pref_key_connectivity_share_notification_state"},
            {"share_launcher", "pref_key_connectivity_share_launcher_state"},
            {"share_clipboard", "pref_key_connectivity_share_clipboard_state"},
            {"share_camera", "pref_key_connectivity_share_camera_state"},
            {"relay_app", "pref_key_connectivity_relay_app_state"},
            {"corp_phone", "pref_key_connectivity_corp_phone_state"},
            {"corp_network", "pref_key_connectivity_corp_network_state"},
            {"corp_network_auto_share", "pref_key_connectivity_corp_network_auto_share_state"},
            {"share_file", "pref_key_connectivity_share_file_state"}
    };

    private MilinkBridgeHandler() {
    }

    public static Bundle handleProviderCall(ContentProvider provider, String method, String arg, Bundle extras) {
        if (!BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
            return null;
        }
        Context context = provider != null ? provider.getContext() : null;
        if (!BridgeProtocol.isAuthorizedCaller(context)) {
            return BridgeProtocol.errorBundle("unauthorized caller");
        }
        String action = extras != null ? extras.getString(BridgeProtocol.EXTRA_ACTION, "") : "";
        String payloadStr = extras != null ? extras.getString(BridgeProtocol.EXTRA_PAYLOAD, "{}") : "{}";
        try {
            JSONObject payload = (payloadStr == null || payloadStr.trim().isEmpty())
                    ? new JSONObject()
                    : new JSONObject(payloadStr);
            ClassLoader cl = context.getClassLoader();
            switch (action) {
                case "ping":
                    return BridgeProtocol.okBundle(handlePing(context).toString());
                case "get_all_settings":
                    return BridgeProtocol.okBundle(handleGetAllSettings(context, cl).toString());
                case "set_connectivity":
                    return BridgeProtocol.okBundle(handleSetConnectivity(context, cl, payload).toString());
                case "set_cast":
                    return BridgeProtocol.okBundle(handleSetCast(context, cl, payload).toString());
                case "set_desktop_position":
                    return BridgeProtocol.okBundle(handleSetDesktopPosition(context, cl, payload).toString());
                case "desktop_device_action":
                    return BridgeProtocol.okBundle(handleDesktopDevice(context, cl, payload).toString());
                case "unlock_action":
                    return BridgeProtocol.okBundle(handleUnlock(context, cl, payload).toString());
                case "invoke_handler":
                    return BridgeProtocol.okBundle(handleInvokeRaw(context, cl, payload).toString());
                case "delete_allowed_device":
                    return BridgeProtocol.okBundle(handleDeleteAllowedDevice(context, payload).toString());
                case "get_settings_pending_intent":
                    return handleGetSettingsPendingIntent(context);
                default:
                    return BridgeProtocol.errorBundle("unknown milink action: " + action);
            }
        } catch (Throwable t) {
            return BridgeProtocol.errorBundle(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private static Bundle handleGetSettingsPendingIntent(Context context) {
        Intent launch = new Intent();
        launch.setClassName(
                context.getPackageName(),
                "com.miui.circulate.world.ui.connectivitysettings.ConnectivityActivity"
        );
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi;
        if (Build.VERSION.SDK_INT >= 34) {
            int mode = Build.VERSION.SDK_INT >= 36
                    ? ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                    : ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
            Bundle opts = ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(mode)
                    .toBundle();
            pi = PendingIntent.getActivity(
                    context,
                    1002,
                    launch,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE,
                    opts
            );
        } else {
            pi = PendingIntent.getActivity(
                    context,
                    1002,
                    launch,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
            );
        }
        Bundle b = BridgeProtocol.okBundle("{\"ready\":true}");
        b.putParcelable("pendingIntent", pi);
        return b;
    }

    private static JSONObject handlePing(Context context) throws Exception {
        JSONObject res = new JSONObject();
        res.put("alive", true);
        res.put("packageName", context.getPackageName());
        res.put("pid", android.os.Process.myPid());
        res.put("sdkInt", Build.VERSION.SDK_INT);
        return res;
    }

    private static JSONObject handleGetAllSettings(Context context, ClassLoader cl) throws Exception {
        JSONObject root = new JSONObject();
        JSONObject connectivity = new JSONObject();
        Object connMgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.ConnectivitySettingManager", context);
        if (connMgr != null) {
            Method handleAction = findMethod(connMgr.getClass(), "handleAction", String.class, String.class, String.class);
            for (String target : CONNECTIVITY_TARGETS) {
                Object appResult = handleAction.invoke(connMgr, "get_status", target, null);
                JSONObject item = parseAppToolResult(appResult);
                // 补充原始 Settings.Secure 值（部分系统/版本会在 handler 内部隐藏不可用项）
                String secureKey = findSecureKey(target);
                if (secureKey != null) {
                    int rawVal = Settings.Secure.getInt(context.getContentResolver(), secureKey, -1);
                    item.put("secureKey", secureKey);
                    item.put("secureValue", rawVal);
                }
                connectivity.put(target, item);
            }
            invokeQuiet(connMgr, "release");
        }
        root.put("connectivity", connectivity);

        int lyraUserSet = Settings.Secure.getInt(context.getContentResolver(), "lyra_is_user_set_cross_notify_btn", -1);
        root.put("lyraUserSetCrossNotify", lyraUserSet);

        JSONObject cast = new JSONObject();
        Object castMgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkCastSettingManager", context);
        if (castMgr != null) {
            Method handleAction = findMethod(castMgr.getClass(), "handleAction", String.class, String.class, String.class);
            cast.put("screen_projection", parseAppToolResult(handleAction.invoke(castMgr, "get_status", "screen_projection", null)));
            cast.put("private_projection", parseAppToolResult(handleAction.invoke(castMgr, "get_status", "private_projection", null)));
            invokeQuiet(castMgr, "release");
        }
        root.put("cast", cast);

        Object posMgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkDesktopPositionManager", context);
        if (posMgr != null) {
            Method handleAction = findMethod(posMgr.getClass(), "handleAction", String.class, String.class);
            root.put("desktopPosition", parseAppToolResult(handleAction.invoke(posMgr, "query", null)));
            invokeQuiet(posMgr, "release");
        }

        Object deskMgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkDesktopDeviceManager", context);
        if (deskMgr != null) {
            Method handleAction = findMethod(deskMgr.getClass(), "handleAction", String.class, String.class, String.class);
            root.put("desktopDevices", parseAppToolResult(handleAction.invoke(deskMgr, "list", null, null)));
            invokeQuiet(deskMgr, "release");
        }

        Object unlockMgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkUnlockManager", context);
        if (unlockMgr != null) {
            Method handleAction = findMethod(unlockMgr.getClass(), "handleAction", String.class, String.class, String.class);
            root.put("unlockDevices", parseAppToolResult(handleAction.invoke(unlockMgr, "list", null, null)));
            invokeQuiet(unlockMgr, "release");
        }

        return root;
    }

    private static JSONObject handleSetConnectivity(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String target = payload.getString("target");
        boolean value = payload.getBoolean("value");
        boolean forceSecure = payload.optBoolean("forceSecure", false);

        Object connMgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.ConnectivitySettingManager", context);
        JSONObject out = new JSONObject();
        if (connMgr != null) {
            Method handleAction = findMethod(connMgr.getClass(), "handleAction", String.class, String.class, String.class);
            Object appResult = handleAction.invoke(connMgr, "set", target, value ? "true" : "false");
            out = parseAppToolResult(appResult);
            invokeQuiet(connMgr, "release");
        }

        String secureKey = findSecureKey(target);
        if (secureKey != null && (forceSecure || !out.optBoolean("success", false))) {
            boolean wrote = Settings.Secure.putInt(context.getContentResolver(), secureKey, value ? 1 : 0);
            if ("share_notification".equals(target)) {
                Settings.Secure.putInt(context.getContentResolver(), "lyra_is_user_set_cross_notify_btn", 1);
            }
            if ("connection_service".equals(target) && wrote) {
                Intent bc = new Intent(value
                        ? "com.milink.service.connectivity.CONNECTION_SERVICE_CHANGED_ON"
                        : "com.milink.service.connectivity.CONNECTION_SERVICE_CHANGED_OFF");
                context.sendBroadcast(bc);
            }
            out.put("secureFallbackApplied", wrote);
            if (wrote) {
                out.put("success", true);
            }
        } else if ("share_notification".equals(target) && out.optBoolean("success", false)) {
            Settings.Secure.putInt(context.getContentResolver(), "lyra_is_user_set_cross_notify_btn", 1);
        }
        return out;
    }

    private static JSONObject handleSetCast(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String target = payload.getString("target");
        boolean value = payload.getBoolean("value");
        Object mgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkCastSettingManager", context);
        if (mgr == null) throw new IllegalStateException("MilinkCastSettingManager not found");
        try {
            Method m = findMethod(mgr.getClass(), "handleAction", String.class, String.class, String.class);
            return parseAppToolResult(m.invoke(mgr, "set", target, value ? "true" : "false"));
        } finally {
            invokeQuiet(mgr, "release");
        }
    }

    private static JSONObject handleSetDesktopPosition(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String position = payload.getString("position");
        Object mgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkDesktopPositionManager", context);
        if (mgr == null) throw new IllegalStateException("MilinkDesktopPositionManager not found");
        try {
            Method m = findMethod(mgr.getClass(), "handleAction", String.class, String.class);
            return parseAppToolResult(m.invoke(mgr, "set", position));
        } finally {
            invokeQuiet(mgr, "release");
        }
    }

    private static JSONObject handleDesktopDevice(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String act = payload.optString("op", "list");
        String device = payload.optString("device", null);
        String val = payload.has("value") ? payload.optString("value", null) : null;
        Object mgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkDesktopDeviceManager", context);
        if (mgr == null) throw new IllegalStateException("MilinkDesktopDeviceManager not found");
        try {
            Method m = findMethod(mgr.getClass(), "handleAction", String.class, String.class, String.class);
            return parseAppToolResult(m.invoke(mgr, act, device, val));
        } finally {
            invokeQuiet(mgr, "release");
        }
    }

    private static JSONObject handleUnlock(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String act = payload.optString("op", "list");
        String device = payload.optString("device", null);
        String val = payload.has("value") ? payload.optString("value", null) : null;
        Object mgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.MilinkUnlockManager", context);
        if (mgr == null) throw new IllegalStateException("MilinkUnlockManager not found");
        try {
            Method m = findMethod(mgr.getClass(), "handleAction", String.class, String.class, String.class);
            return parseAppToolResult(m.invoke(mgr, act, device, val));
        } finally {
            invokeQuiet(mgr, "release");
        }
    }

    private static JSONObject handleInvokeRaw(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String handler = payload.getString("handler");
        if ("deviceControl".equals(handler)) {
            Object mgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.DeviceControlHandler", context);
            try {
                Method m = findMethod(mgr.getClass(), "handle", String.class, String.class, String.class);
                return parseAppToolResult(m.invoke(mgr,
                        payload.optString("op", "get_status"),
                        optNullable(payload, "device"),
                        optNullable(payload, "deviceType")));
            } finally {
                invokeQuiet(mgr, "release");
            }
        } else if ("tvControl".equals(handler)) {
            Object mgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.TvControlHandler", context);
            try {
                Method m = findMethod(mgr.getClass(), "handle", String.class, String.class, Integer.class, String.class);
                Integer mode = payload.has("pipMode") && !payload.isNull("pipMode") ? payload.getInt("pipMode") : null;
                return parseAppToolResult(m.invoke(mgr,
                        payload.optString("op", "scan_devices"),
                        optNullable(payload, "device"),
                        mode,
                        optNullable(payload, "note")));
            } finally {
                invokeQuiet(mgr, "release");
            }
        } else if ("screenMedia".equals(handler)) {
            Object mgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.ScreenMediaHandler", context);
            try {
                Method m = findMethod(mgr.getClass(), "handle", String.class, String.class,
                        java.util.List.class, String.class, String.class, String.class, String.class, Integer.class, String.class);
                java.util.List<String> files = null;
                if (payload.has("files") && !payload.isNull("files")) {
                    files = new java.util.ArrayList<>();
                    JSONArray arr = payload.getJSONArray("files");
                    for (int i = 0; i < arr.length(); i++) {
                        files.add(arr.getString(i));
                    }
                }
                Integer idx = payload.has("screenIndex") && !payload.isNull("screenIndex") ? payload.getInt("screenIndex") : null;
                return parseAppToolResult(m.invoke(mgr,
                        payload.optString("op", "scan_devices"),
                        optNullable(payload, "device"),
                        files,
                        optNullable(payload, "actionType"),
                        optNullable(payload, "appName"),
                        optNullable(payload, "deviceType"),
                        optNullable(payload, "mode"),
                        idx,
                        optNullable(payload, "pkgName")));
            } finally {
                invokeQuiet(mgr, "release");
            }
        }
        throw new IllegalArgumentException("Unsupported handler: " + handler);
    }

    private static JSONObject handleDeleteAllowedDevice(Context context, JSONObject payload) throws Exception {
        String deviceId = payload.getString("deviceId");
        String feature = payload.optString("feature", "share_launcher");
        Bundle extras = new Bundle();
        extras.putString("deviceId", deviceId);
        Bundle res = context.getContentResolver().call(
                Uri.parse("content://com.milink.settingsprovider/deviceInfo"),
                "deleteDevice",
                feature,
                extras
        );
        JSONObject obj = new JSONObject();
        obj.put("success", true);
        obj.put("feature", feature);
        obj.put("deviceId", deviceId);
        if (res != null) {
            obj.put("bundle", res.toString());
        }
        return obj;
    }

    private static String optNullable(JSONObject obj, String key) {
        if (!obj.has(key) || obj.isNull(key)) return null;
        String val = obj.optString(key, null);
        return (val != null && val.isEmpty()) ? null : val;
    }

    private static String findSecureKey(String target) {
        for (String[] pair : SECURE_KEY_PAIRS) {
            if (pair[0].equals(target)) return pair[1];
        }
        return null;
    }

    private static Object newHandlerInstance(ClassLoader cl, String className, Context context) {
        try {
            Class<?> cls = cl.loadClass(className);
            Constructor<?> ctor = cls.getConstructor(Context.class);
            ctor.setAccessible(true);
            return ctor.newInstance(context);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) throws NoSuchMethodException {
        Method m = cls.getMethod(name, params);
        m.setAccessible(true);
        return m;
    }

    private static void invokeQuiet(Object obj, String methodName) {
        if (obj == null) return;
        try {
            Method m = obj.getClass().getMethod(methodName);
            m.setAccessible(true);
            m.invoke(obj);
        } catch (Throwable ignored) {
        }
    }

    /**
     * com.aios.apptoolsdk.b 结构为 (String message, boolean success)，通过字段类型自适应 R8 方法混淆。
     */
    private static JSONObject parseAppToolResult(Object resultObj) throws Exception {
        JSONObject json = new JSONObject();
        if (resultObj == null) {
            json.put("success", false);
            json.put("message", "null result");
            return json;
        }
        boolean success = false;
        String message = "";
        for (Field f : resultObj.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            if (f.getType() == boolean.class) {
                success = f.getBoolean(resultObj);
            } else if (f.getType() == String.class) {
                Object v = f.get(resultObj);
                if (v != null) message = (String) v;
            }
        }
        json.put("success", success);
        json.put("raw", message);
        try {
            if (message.trim().startsWith("{")) {
                JSONObject inner = new JSONObject(message);
                json.put("parsed", inner);
                if (inner.has("value")) {
                    json.put("value", inner.get("value"));
                }
            }
        } catch (Throwable ignored) {
        }
        return json;
    }
}
