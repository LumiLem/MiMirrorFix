package com.xiaomi.mirror.fix.hook;

import android.os.Bundle;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 跨屏协同 PC / Mac 设备兼容性辅助类：
 * - 让 Mac (13..=17) 与其他 Windows 电脑 (21 / CommonPc) 显示在融合设备中心；
 * - 让 Windows PC (4 / 21) 在锁屏状态下也能以独立应用窗口模式 (0x1800) 启动。
 */
public final class MirrorDeviceCompatHelper {

    /**
     * VIRTUAL_DISPLAY_FLAG_OWN_DISPLAY_GROUP (0x800) | VIRTUAL_DISPLAY_FLAG_ALWAYS_UNLOCKED (0x1000).
     */
    public static final int VIRTUAL_DISPLAY_FLAG_UNLOCKED_GROUP = 0x1800;

    public static final int CONNECT_MEDIUM_WIFI_P2P = 0x20;
    public static final int CONNECT_MEDIUM_WIFI_LAN = 0x80;

    public static final int UNLIMITED_MAX_SCREEN_COUNT = 8;

    private static final ConcurrentHashMap<String, Object> sOnlineTrustedDevices = new ConcurrentHashMap<>();

    private MirrorDeviceCompatHelper() {
    }

    public static boolean isMacDeviceType(int deviceType) {
        return deviceType >= 13 && deviceType <= 17;
    }

    public static boolean isCommonPcDeviceType(int deviceType) {
        return deviceType == 21;
    }

    public static boolean isMacOrCommonPc(int deviceType) {
        return isMacDeviceType(deviceType) || isCommonPcDeviceType(deviceType);
    }

    public static String mapFusionDeviceType(int deviceType, String original) {
        if (isMacDeviceType(deviceType)) {
            return "Mac";
        }
        if (isCommonPcDeviceType(deviceType)) {
            return "CommonPc";
        }
        return original;
    }

    public static void ensureMacRemoteControlFlag(Bundle bundle, String platform) {
        if (bundle != null && "Mac".equals(platform)) {
            bundle.putBoolean("is_support_remote_control", true);
        }
    }

    /**
     * 决定 MiuiPlusClient.isDeviceValid 是否允许 Mac 进入融合设备中心，
     * 不再伪造 is_support_remote_control，以便远程控制入口按真实能力显隐。
     */
    public static boolean shouldAllowMacInFusionCenter(
            String platform, boolean isLyra, int accountStatus, boolean supportSendApp) {
        return "Mac".equals(platform) && supportSendApp && (isLyra || accountStatus == 1);
    }

    /**
     * 兼容旧版 com.milink.service：当宿主缺少 MacCard / CommonPcCard 原生卡片类时，
     * 回退映射为 "Windows" 以复用 PcCard 卡片与妙享桌面入口。
     */
    public static String resolveCompatCirculateDeviceType(
            String platform,
            String currentDeviceType,
            boolean supportsMacCard,
            boolean supportsCommonPcCard
    ) {
        if ("Mac".equals(platform) && !supportsMacCard) {
            return "Windows";
        }
        if ("CommonPc".equals(platform) && !supportsCommonPcCard) {
            return "Windows";
        }
        return currentDeviceType;
    }

    public static int computeLockscreenSubscreenFlags(int origFlags, int sdkInt, int miuiPowerVersion) {
        if (origFlags != 0) {
            return origFlags;
        }
        if (sdkInt > 33 || (sdkInt >= 32 && miuiPowerVersion >= 1)) {
            return VIRTUAL_DISPLAY_FLAG_UNLOCKED_GROUP;
        }
        return origFlags;
    }

    /**
     * 解除副屏数量上限：开启时将最大并发副屏数至少提升至 {@link #UNLIMITED_MAX_SCREEN_COUNT}。
     */
    public static int computeMaxScreenCount(int originalMax, boolean unlimited) {
        return unlimited ? Math.max(originalMax, UNLIMITED_MAX_SCREEN_COUNT) : originalMax;
    }

    /**
     * 判断当前副屏数在解除上限模式下是否允许继续打开新副屏。
     */
    public static boolean shouldAllowSubscreenCount(int currentCount, boolean unlimited) {
        return unlimited && currentCount < UNLIMITED_MAX_SCREEN_COUNT;
    }

    /**
     * 将 RemoteDevicePC 的纯 Wi-Fi P2P (0x20) 建连介质替换为局域网 WLAN (0x80)；
     * 保留 BLE (0x02) 等其他介质不变。
     */
    public static int computePcMirrorWlanMediumType(int origMediumType) {
        if (origMediumType == CONNECT_MEDIUM_WIFI_P2P) {
            return CONNECT_MEDIUM_WIFI_LAN;
        }
        return origMediumType;
    }

    /**
     * 安全反射读取并改写 ClientChannelOptionsV2.connectMediumType（0x20 -> 0x80）。
     */
    public static boolean applyPcWlanMediumOverride(Object clientChannelOptionsV2) {
        if (clientChannelOptionsV2 == null) {
            return false;
        }
        try {
            Class<?> cls = clientChannelOptionsV2.getClass();
            Method getter = cls.getMethod("getConnectMediumType");
            Object val = getter.invoke(clientChannelOptionsV2);
            if (!(val instanceof Integer)) {
                return false;
            }
            int orig = (Integer) val;
            int updated = computePcMirrorWlanMediumType(orig);
            if (updated == orig) {
                return false;
            }
            Method setter = cls.getMethod("setConnectMediumType", int.class);
            setter.invoke(clientChannelOptionsV2, updated);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void trackDevice(Object trustedDeviceInfo) {
        String id = readTrustedDeviceId(trustedDeviceInfo);
        if (id != null && !id.isEmpty()) {
            sOnlineTrustedDevices.put(id, trustedDeviceInfo);
        }
    }

    public static void untrackDevice(Object trustedDeviceInfo) {
        String id = readTrustedDeviceId(trustedDeviceInfo);
        if (id != null && !id.isEmpty()) {
            sOnlineTrustedDevices.remove(id);
        }
    }

    public static Object getTrackedDevice(String deviceId) {
        if (deviceId == null || deviceId.isEmpty()) {
            return null;
        }
        return sOnlineTrustedDevices.get(deviceId);
    }

    public static void clearTrackedDevices() {
        sOnlineTrustedDevices.clear();
    }

    public static String readTrustedDeviceId(Object trustedDeviceInfo) {
        if (trustedDeviceInfo == null) {
            return null;
        }
        Class<?> cls = trustedDeviceInfo.getClass();
        for (String name : new String[]{"e", "getDeviceId"}) {
            try {
                Method m = cls.getMethod(name);
                if (m.getParameterTypes().length == 0 && m.getReturnType() == String.class) {
                    Object val = m.invoke(trustedDeviceInfo);
                    if (val instanceof String) {
                        return (String) val;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        for (String fieldName : new String[]{"mDeviceId", "deviceId"}) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object val = f.get(trustedDeviceInfo);
                if (val instanceof String) {
                    return (String) val;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static int readTrustedDeviceType(Object trustedDeviceInfo) {
        if (trustedDeviceInfo == null) {
            return -1;
        }
        Class<?> cls = trustedDeviceInfo.getClass();
        for (String name : new String[]{"g", "getDeviceType"}) {
            try {
                Method m = cls.getMethod(name);
                if (m.getParameterTypes().length == 0 && m.getReturnType() == int.class) {
                    Object val = m.invoke(trustedDeviceInfo);
                    if (val instanceof Integer) {
                        return (Integer) val;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        for (String fieldName : new String[]{"mDeviceType", "deviceType"}) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                Object val = f.get(trustedDeviceInfo);
                if (val instanceof Integer) {
                    return (Integer) val;
                }
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }
}
