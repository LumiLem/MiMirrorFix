package com.xiaomi.mirror.fix.bridge;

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
import java.util.LinkedHashMap;
import java.util.Map;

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
            {"share_launcher", "pref_key_share_launcher_switch"},
            {"share_clipboard", "pref_key_connectivity_share_clipboard_state"},
            {"share_camera", "pref_key_connectivity_share_camera_state"},
            {"relay_app", "pref_key_connectivity_relay_app_state"},
            {"corp_phone", "pref_key_connectivity_relay_call_state"},
            {"corp_network", "pref_key_connectivity_corp_network_state"},
            {"corp_network_auto_share", "pref_key_easy_tether_auto_connect_state"},
            {"share_file", "pref_key_connectivity_share_file_state"},
            {"mirror_switch", "pref_key_mirror_switch"},
            {"connect_car", "pref_key_connectivity_connect_car_state"}
    };

    private static final String[][] LEGACY_ALIAS_KEYS = new String[][]{
            {"share_launcher", "pref_key_connectivity_share_launcher_state"},
            {"corp_phone", "pref_key_connectivity_corp_phone_state"},
            {"corp_network_auto_share", "pref_key_connectivity_corp_network_auto_share_state"}
    };

    private static final String[] DIRECT_SECURE_TARGETS = new String[]{
            "mirror_switch",
            "connect_car"
    };

    private static final String[] OTHER_DEVICE_FEATURES = new String[]{
            "corp_network",
            "corp_phone",
            "share_camera",
            "share_clipboard",
            "share_file",
            "relay_app"
    };

    public static final String CLS_DESKTOP_DEVICE_MGR = "com.milink.service.osbot.handler.MilinkDesktopDeviceManager";
    public static final String CLS_UNLOCK_MGR = "com.milink.service.osbot.handler.MilinkUnlockManager";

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
            Bundle forwarded = forwardToCrossDeviceServiceIfNeeded(provider, context, arg, extras, action);
            if (forwarded != null) {
                return forwarded;
            }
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
                case "set_allowed_device_status":
                    return BridgeProtocol.okBundle(handleSetAllowedDeviceStatus(context, payload).toString());
                case "get_settings_pending_intent":
                    return handleGetSettingsPendingIntent(context);
                case "get_native_notify_state":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleGetState(context, cl).toString());
                case "set_pad_receive_state":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleSetPadReceiveState(context, cl, payload).toString());
                case "start_native_notify_discovery":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleStartDiscovery(context, cl).toString());
                case "native_notify_subscribe":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleSubscribeApps(context, cl, payload).toString());
                case "native_notify_remove_sub":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleRemoveSubscription(context, cl, payload).toString());
                case "native_notify_set_device_switch":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleSetDeviceSwitch(context, cl, payload).toString());
                case "fetch_remote_apps":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleFetchRemoteApps(context, cl, payload).toString());
                case "get_native_history":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleGetHistory(context, cl).toString());
                case "clear_native_history":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleClearHistory(context).toString());
                case "delete_native_history_entry":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleDeleteHistoryEntry(context, payload).toString());
                case "set_native_history_config":
                    return BridgeProtocol.okBundle(MilinkNotificationHelper.handleSetHistoryConfig(context, payload).toString());
                case "get_native_history_icons":
                    return BridgeProtocol.okBundle(
                            NotifyHistoryIconCache.exportIconsForPackages(context, payload.optJSONArray("packages")).toString()
                    );
                case "get_feature_notify_pending_intent":
                    return MilinkNotificationHelper.handleGetFeatureNotificationPendingIntent(context, cl, payload);
                default:
                    return BridgeProtocol.errorBundle("unknown milink action: " + action);
            }
        } catch (Throwable t) {
            return BridgeProtocol.errorBundle(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static boolean isCrossDeviceNotifAction(String action) {
        return "get_native_notify_state".equals(action)
                || "set_pad_receive_state".equals(action)
                || "start_native_notify_discovery".equals(action)
                || "native_notify_subscribe".equals(action)
                || "native_notify_remove_sub".equals(action)
                || "native_notify_set_device_switch".equals(action)
                || "fetch_remote_apps".equals(action)
                || "get_native_history".equals(action)
                || "clear_native_history".equals(action)
                || "delete_native_history_entry".equals(action)
                || "set_native_history_config".equals(action)
                || "get_native_history_icons".equals(action);
    }

    private static Bundle forwardToCrossDeviceServiceIfNeeded(
            ContentProvider provider,
            Context context,
            String arg,
            Bundle extras,
            String action
    ) {
        if (context == null || !isCrossDeviceNotifAction(action)) {
            return null;
        }
        if (extras != null && extras.getBoolean("_mmf_forwarded", false)) {
            return null;
        }
        if (provider != null && MilinkNotificationHelper.CLS_SUB_RESULTS_PROVIDER.equals(provider.getClass().getName())) {
            return null;
        }
        if (MilinkNotificationHelper.isCrossDeviceServiceProcess(context)) {
            return null;
        }
        try {
            Bundle forwardExtras = extras != null ? new Bundle(extras) : new Bundle();
            forwardExtras.putBoolean("_mmf_forwarded", true);
            Bundle res = context.getContentResolver().call(
                    Uri.parse("content://" + BridgeProtocol.SUB_RESULTS_AUTHORITY),
                    BridgeProtocol.CALL_METHOD_BRIDGE,
                    arg,
                    forwardExtras
            );
            if (res != null && res.containsKey(BridgeProtocol.EXTRA_OK)) {
                return res;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Bundle handleGetSettingsPendingIntent(Context context) {
        Intent launch = new Intent();
        launch.setClassName(
                context.getPackageName(),
                "com.miui.circulate.world.ui.connectivitysettings.ConnectivityActivity"
        );
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = BridgeProtocol.createLaunchPendingIntent(context, 1002, launch);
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
        BridgeProtocol.appendHostRuntimeInfo(res);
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
                    if (rawVal < 0) {
                        String aliasKey = findAliasSecureKey(target);
                        if (aliasKey != null) {
                            int aliasVal = Settings.Secure.getInt(context.getContentResolver(), aliasKey, -1);
                            if (aliasVal >= 0) {
                                rawVal = aliasVal;
                            }
                        }
                    }
                    item.put("secureKey", secureKey);
                    item.put("secureValue", rawVal);
                }
                item.put("nativeOnly", false);
                connectivity.put(target, item);
            }
            invokeQuiet(connMgr, "release");
        }
        for (String target : DIRECT_SECURE_TARGETS) {
            String secureKey = findSecureKey(target);
            int rawVal = secureKey != null ? Settings.Secure.getInt(context.getContentResolver(), secureKey, -1) : -1;
            JSONObject item = new JSONObject();
            item.put("success", false);
            item.put("nativeOnly", true);
            item.put("secureKey", secureKey != null ? secureKey : "");
            item.put("secureValue", rawVal);
            if (rawVal >= 0) {
                item.put("value", rawVal == 1);
                item.put("raw", "{\"key\":\"" + target + "\",\"value\":" + (rawVal == 1) + "}");
            } else {
                item.put("raw", "Settings.Secure 暂未写入该键 (" + secureKey + ")");
            }
            connectivity.put(target, item);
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

        Object deskMgr = newHandlerInstance(cl, CLS_DESKTOP_DEVICE_MGR, context);
        if (deskMgr != null) {
            Method handleAction = findMethod(deskMgr.getClass(), "handleAction", String.class, String.class, String.class);
            root.put("desktopDevices", parseAppToolResult(handleAction.invoke(deskMgr, "list", null, null)));
            invokeQuiet(deskMgr, "release");
        }
        root.put("desktopDeviceList", readFeatureDevicesJsonArray(context, cl, "share_launcher"));

        Object unlockMgr = newHandlerInstance(cl, CLS_UNLOCK_MGR, context);
        if (unlockMgr != null) {
            Method handleAction = findMethod(unlockMgr.getClass(), "handleAction", String.class, String.class, String.class);
            root.put("unlockDevices", parseAppToolResult(handleAction.invoke(unlockMgr, "list", null, null)));
            invokeQuiet(unlockMgr, "release");
        }
        root.put("unlockDeviceList", readFeatureDevicesJsonArray(context, cl, "share_unlock"));

        JSONArray otherFeatureDevices = new JSONArray();
        for (String feature : OTHER_DEVICE_FEATURES) {
            JSONArray devs = readFeatureDevicesJsonArray(context, cl, feature);
            if (devs.length() > 0) {
                JSONObject group = new JSONObject();
                group.put("feature", feature);
                group.put("devices", devs);
                otherFeatureDevices.put(group);
            }
        }
        root.put("otherFeatureDevices", otherFeatureDevices);

        return root;
    }

    private static JSONObject handleSetConnectivity(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String target = payload.getString("target");
        boolean value = payload.getBoolean("value");
        boolean forceSecure = payload.optBoolean("forceSecure", false);

        String secureKey = findSecureKey(target);
        if (isDirectSecureTarget(target) && secureKey != null) {
            boolean wrote = Settings.Secure.putInt(context.getContentResolver(), secureKey, value ? 1 : 0);
            JSONObject directOut = new JSONObject();
            directOut.put("success", wrote);
            directOut.put("secureFallbackApplied", wrote);
            directOut.put("raw", wrote
                    ? (target + " 已写入 Settings.Secure (" + secureKey + "=" + (value ? 1 : 0) + ")")
                    : ("写入 Settings.Secure 失败: " + secureKey));
            return directOut;
        }

        Object connMgr = newHandlerInstance(cl, "com.milink.service.osbot.handler.ConnectivitySettingManager", context);
        JSONObject out = new JSONObject();
        if (connMgr != null) {
            Method handleAction = findMethod(connMgr.getClass(), "handleAction", String.class, String.class, String.class);
            Object appResult = handleAction.invoke(connMgr, "set", target, value ? "true" : "false");
            out = parseAppToolResult(appResult);
            invokeQuiet(connMgr, "release");
        }

        if (secureKey != null && (forceSecure || !out.optBoolean("success", false))) {
            boolean wrote = Settings.Secure.putInt(context.getContentResolver(), secureKey, value ? 1 : 0);
            String aliasKey = findAliasSecureKey(target);
            if (aliasKey != null) {
                Settings.Secure.putInt(context.getContentResolver(), aliasKey, value ? 1 : 0);
            }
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
        String device = optNullable(payload, "device");
        String val = optNullable(payload, "value");
        Object mgr = newHandlerInstance(cl, CLS_DESKTOP_DEVICE_MGR, context);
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
        String device = optNullable(payload, "device");
        String val = optNullable(payload, "value");
        Object mgr = newHandlerInstance(cl, CLS_UNLOCK_MGR, context);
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
        } else if ("desktopDevice".equals(handler)) {
            return handleDesktopDevice(context, cl, payload);
        } else if ("unlock".equals(handler)) {
            return handleUnlock(context, cl, payload);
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
        return buildDeviceProviderResult(res, feature, deviceId);
    }

    private static JSONObject handleSetAllowedDeviceStatus(Context context, JSONObject payload) throws Exception {
        String deviceId = payload.getString("deviceId");
        String feature = payload.getString("feature");
        boolean enabled = payload.optBoolean("enabled", false);
        Bundle extras = new Bundle();
        extras.putString("deviceId", deviceId);
        extras.putInt("status", enabled ? 1 : 0);
        Bundle res = context.getContentResolver().call(
                Uri.parse("content://com.milink.settingsprovider/deviceInfo"),
                "updateDevicestatus",
                feature,
                extras
        );
        return buildDeviceProviderResult(res, feature, deviceId);
    }

    private static JSONObject buildDeviceProviderResult(Bundle res, String feature, String deviceId) throws Exception {
        boolean success = true;
        String errorMsg = "";
        if (res != null) {
            if (res.containsKey("success")) {
                success = res.getBoolean("success", true);
            } else if (res.containsKey("result")) {
                success = res.getBoolean("result", true);
            } else if (res.containsKey("code")) {
                int code = res.getInt("code", 0);
                if (code != 0) success = false;
            }
            if (!success) {
                errorMsg = res.getString("message", res.getString("error", ""));
            }
        }
        JSONObject obj = new JSONObject();
        obj.put("success", success);
        obj.put("feature", feature);
        obj.put("deviceId", deviceId);
        if (!errorMsg.isEmpty()) {
            obj.put("message", errorMsg);
        }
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

    /**
     * 查找 MilinkDesktopDeviceManager / MilinkUnlockManager 内的 getDeviceTypeName(int) 方法。
     */
    public static Method findGetDeviceTypeNameMethod(Class<?> cls) {
        if (cls == null) return null;
        try {
            Method m = cls.getDeclaredMethod("getDeviceTypeName", int.class);
            if (m.getReturnType() == String.class) {
                m.setAccessible(true);
                return m;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * 对齐 com.miui.circulate.world.ui.connectivitysettings.device.DeviceType 真实枚举值，
     * 修复 MilinkDesktopDeviceManager / MilinkUnlockManager 将 PC(4) 误映射为“车机”的问题。
     */
    public static String resolveDeviceTypeName(int deviceType) {
        switch (deviceType) {
            case 1:
                return "手机";
            case 2:
                return "平板";
            case 3:
                return "电视";
            case 4:
                return "PC";
            case 5:
                return "音箱";
            case 6:
                return "穿戴设备";
            case 7:
                return "Vela 音箱";
            case 8:
                return "车机";
            case 9:
                return "路由器";
            case 10:
                return "相机";
            case 11:
            case 1100:
                return "iPhone";
            case 12:
            case 1200:
                return "iPad";
            case 13:
                return "iMac";
            case 14:
                return "MacBook";
            case 15:
                return "Mac Studio";
            case 16:
                return "Mac mini";
            case 17:
                return "Mac Pro";
            case 18:
                return "眼镜";
            case 19:
                return "手表";
            case 20:
                return "Mac";
            case 21:
                return "其他电脑";
            case 16777280:
                return "Apple Watch";
            default:
                return deviceType > 0 ? ("设备(" + deviceType + ")") : "设备";
        }
    }

    /**
     * 直接解析 Settings.Secure 中 share_launcher / share_unlock 等 JSON 列表为结构化设备信息，
     * 使用准确的 DeviceType 映射，并结合 DesktopSynergyManager 读取实时协同状态。
     */
    private static JSONArray readFeatureDevicesJsonArray(Context context, ClassLoader cl, String featureName) {
        JSONArray result = new JSONArray();
        if (context == null || featureName == null) return result;

        Object synergyMgr = null;
        Method isSynergyMethod = null;
        if ("share_launcher".equals(featureName) && cl != null) {
            try {
                Class<?> cls = cl.loadClass("com.miui.circulate.api.protocol.synergy.manager.DesktopSynergyManager");
                synergyMgr = cls.getDeclaredConstructor().newInstance();
                Method initMethod = cls.getMethod("init", Context.class);
                initMethod.setAccessible(true);
                initMethod.invoke(synergyMgr, context);
                isSynergyMethod = cls.getMethod("isSynergy", String.class);
                isSynergyMethod.setAccessible(true);
            } catch (Throwable ignored) {
                synergyMgr = null;
                isSynergyMethod = null;
            }
        }

        try {
            String raw = Settings.Secure.getString(context.getContentResolver(), featureName);
            if (raw == null || !raw.trim().startsWith("{")) {
                return result;
            }
            JSONObject root = new JSONObject(raw);
            JSONArray featureItems = root.optJSONArray("featureItem");
            if (featureItems == null) {
                return result;
            }
            Map<String, JSONObject> dedupById = new LinkedHashMap<>();
            for (int i = 0; i < featureItems.length(); i++) {
                JSONObject item = featureItems.optJSONObject(i);
                if (item == null) continue;
                JSONArray devList = item.optJSONArray("deviceList");
                if (devList == null) continue;
                for (int j = 0; j < devList.length(); j++) {
                    JSONObject d = devList.optJSONObject(j);
                    if (d == null) continue;
                    String id = d.optString("deviceId", "");
                    if (id.isEmpty()) continue;
                    int devType = d.optInt("deviceType", 0);
                    int status = d.optInt("status", 0);
                    long lastUsed = d.optLong("lastUsedTime", 0L);

                    JSONObject existing = dedupById.get(id);
                    if (existing != null && existing.optLong("lastUsedTime", 0L) >= lastUsed) {
                        continue;
                    }
                    boolean synergy = false;
                    if (synergyMgr != null && isSynergyMethod != null) {
                        try {
                            synergy = Boolean.TRUE.equals(isSynergyMethod.invoke(synergyMgr, id));
                        } catch (Throwable ignored) {
                        }
                    }
                    JSONObject entry = new JSONObject();
                    entry.put("deviceId", id);
                    entry.put("deviceName", d.optString("deviceName", id));
                    entry.put("deviceType", devType);
                    entry.put("deviceTypeName", resolveDeviceTypeName(devType));
                    entry.put("status", status);
                    entry.put("enabled", status == 1);
                    entry.put("synergyActive", synergy);
                    entry.put("lastUsedTime", lastUsed);
                    entry.put("extra", d.optString("extra", ""));
                    dedupById.put(id, entry);
                }
            }
            for (JSONObject entry : dedupById.values()) {
                result.put(entry);
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static String findSecureKey(String target) {
        for (String[] pair : SECURE_KEY_PAIRS) {
            if (pair[0].equals(target)) return pair[1];
        }
        return null;
    }

    private static String findAliasSecureKey(String target) {
        for (String[] pair : LEGACY_ALIAS_KEYS) {
            if (pair[0].equals(target)) return pair[1];
        }
        return null;
    }

    private static boolean isDirectSecureTarget(String target) {
        for (String direct : DIRECT_SECURE_TARGETS) {
            if (direct.equals(target)) return true;
        }
        return false;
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
