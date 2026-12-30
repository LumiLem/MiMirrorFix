package com.xiaomi.mirror.fix.bridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * 跨进程统一特性开关配置表：
 * - 宿主进程侧通过 {@link Reader} 读取（LibXposed 使用 RemotePreferences，传统 Xposed 使用 XSharedPreferences）；
 * - UI 进程侧通过 {@link UiStore} 读写并自动触发跨进程同步。
 * 默认仅开启通用便捷增强与推荐的超级小爱焦点样式同步；低版本跨屏修复、平板原生通知解锁与增强/亮屏等按需项默认关闭。
 */
public final class FeatureConfig {

    public static final String PREFS_NAME = "mimirror_config";

    public static final String SCOPE_SYSTEM_TRADITIONAL = "android";
    public static final String SCOPE_SYSTEM_LIBXPOSED = "system";

    // 跨屏协同服务 / 系统框架 (com.xiaomi.mirror & android)
    public static final String KEY_FIX_LOCK_PASSWORD = "fix_lock_password";
    public static final String KEY_FIX_TRANSITION_READY = "fix_transition_ready";
    public static final String KEY_FIX_SUBSCREEN_SUPPORT = "fix_subscreen_support";
    public static final String KEY_FIX_FOREGROUND_COMPAT = "fix_foreground_compat";
    public static final String KEY_FIX_SYSTEM_SERVER_TASK = "fix_system_server_task";
    public static final String KEY_FUSION_CENTER_MAC_COMMON_PC = "fusion_center_mac_common_pc";
    public static final String KEY_PC_LOCKSCREEN_SUBSCREEN = "pc_lockscreen_subscreen";
    public static final String KEY_PC_MIRROR_WLAN_CONNECT = "pc_mirror_wlan_connect";
    public static final String KEY_PC_DISABLE_PROJECTION_EMBEDDING = "pc_disable_projection_embedding";
    public static final String KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH = "system_no_kill_on_projection_switch";
    public static final String KEY_PC_UNLIMIT_SCREEN_COUNT = "pc_unlimit_screen_count";
    public static final String KEY_PC_BYPASS_APPLOCK = "pc_bypass_applock";
    public static final String KEY_PC_BYPASS_PRIVACY_BLOCK = "pc_bypass_privacy_block";

    // 设备互联 (com.milink.service)
    public static final String KEY_FIX_MILINK_DELETE_DEVICE = "fix_milink_delete_device";
    public static final String KEY_INJECT_MILINK_SETTINGS = "inject_milink_settings_entry";

    // 设备互联 - 平板原生跨设备通知 (com.milink.service)
    public static final String KEY_UNLOCK_PAD_NATIVE_NOTIFY = "unlock_pad_native_notify";
    public static final String KEY_NATIVE_NOTIFY_BIDIRECTIONAL = "native_notify_bidirectional";
    public static final String KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN = "native_notify_bypass_lockscreen";
    public static final String KEY_NATIVE_NOTIFY_ALL_APPS = "native_notify_all_apps";

    // 超级小爱 & 系统界面焦点增强 (com.miui.voiceassist / com.android.systemui)
    public static final String KEY_BYPASS_VA_LOCKSCREEN = "bypass_va_lockscreen_restriction";
    public static final String KEY_BYPASS_VA_LOCKSCREEN_FOCUS = "bypass_va_lockscreen_focus";
    public static final String KEY_FORWARD_FOCUS_ISLAND = "forward_focus_island";
    public static final String KEY_BYPASS_VA_DESKTOP_FILTER = "bypass_va_desktop_filter";
    public static final String KEY_FOCUS_SYSTEMUI_ENHANCED = "focus_systemui_enhanced";

    // 跨设备超级剪贴板增强 (android / com.milink.service / com.miui.phrase)
    public static final String KEY_UNLOCK_SUPER_CLIPBOARD = "unlock_super_clipboard";
    public static final String KEY_UNLOCK_IME_BOTTOM_BAR = "unlock_ime_bottom_bar";

    // 跨设备通知方案状态 (UI 同步给宿主用于动态适配设备互联入口)
    public static final String KEY_SOLUTION_VOICEASSIST_ENABLED = "solution_voiceassist_enabled";
    public static final String KEY_SOLUTION_NATIVE_ENABLED = "solution_native_enabled";
    public static final String KEY_THROTTLE_BURST_PROGRESS = "throttle_burst_progress";

    public static final String[] ALL_KEYS = new String[]{
            KEY_FIX_LOCK_PASSWORD,
            KEY_FIX_TRANSITION_READY,
            KEY_FIX_SUBSCREEN_SUPPORT,
            KEY_FIX_FOREGROUND_COMPAT,
            KEY_FIX_SYSTEM_SERVER_TASK,
            KEY_FUSION_CENTER_MAC_COMMON_PC,
            KEY_PC_LOCKSCREEN_SUBSCREEN,
            KEY_PC_MIRROR_WLAN_CONNECT,
            KEY_PC_DISABLE_PROJECTION_EMBEDDING,
            KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH,
            KEY_PC_UNLIMIT_SCREEN_COUNT,
            KEY_PC_BYPASS_APPLOCK,
            KEY_PC_BYPASS_PRIVACY_BLOCK,
            KEY_FIX_MILINK_DELETE_DEVICE,
            KEY_INJECT_MILINK_SETTINGS,
            KEY_UNLOCK_PAD_NATIVE_NOTIFY,
            KEY_NATIVE_NOTIFY_BIDIRECTIONAL,
            KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN,
            KEY_NATIVE_NOTIFY_ALL_APPS,
            KEY_BYPASS_VA_LOCKSCREEN,
            KEY_BYPASS_VA_LOCKSCREEN_FOCUS,
            KEY_FORWARD_FOCUS_ISLAND,
            KEY_BYPASS_VA_DESKTOP_FILTER,
            KEY_FOCUS_SYSTEMUI_ENHANCED,
            KEY_UNLOCK_SUPER_CLIPBOARD,
            KEY_UNLOCK_IME_BOTTOM_BAR,
            KEY_SOLUTION_VOICEASSIST_ENABLED,
            KEY_SOLUTION_NATIVE_ENABLED,
            KEY_THROTTLE_BURST_PROGRESS
    };

    public static boolean isLowVersionCompatSdk() {
        return Build.VERSION.SDK_INT <= 35;
    }

    public static boolean isAndroid13OrLower() {
        return Build.VERSION.SDK_INT <= 33;
    }

    public static boolean getDefaultValue(String key) {
        if (KEY_FIX_MILINK_DELETE_DEVICE.equals(key)
                || KEY_INJECT_MILINK_SETTINGS.equals(key)
                || KEY_NATIVE_NOTIFY_ALL_APPS.equals(key)
                || KEY_BYPASS_VA_LOCKSCREEN_FOCUS.equals(key)
                || KEY_FORWARD_FOCUS_ISLAND.equals(key)
                || KEY_SOLUTION_VOICEASSIST_ENABLED.equals(key)
                || KEY_THROTTLE_BURST_PROGRESS.equals(key)) {
            return true;
        }
        if (KEY_FIX_FOREGROUND_COMPAT.equals(key)) {
            return isAndroid13OrLower();
        }
        if (KEY_FIX_LOCK_PASSWORD.equals(key)
                || KEY_FIX_TRANSITION_READY.equals(key)
                || KEY_FIX_SUBSCREEN_SUPPORT.equals(key)
                || KEY_FIX_SYSTEM_SERVER_TASK.equals(key)) {
            return isLowVersionCompatSdk();
        }
        return false;
    }

    public interface ScopeRequestCallback {
        void onResult(boolean ok, List<String> approvedScopes, String error);
    }

    public interface UiStateListener {
        void onUiStoreStateChanged();
    }

    public interface Reader {
        boolean getBoolean(String key, boolean defaultValue);
    }

    public interface UiStore {
        boolean getBoolean(String key, boolean defaultValue);

        void putBoolean(String key, boolean value);

        boolean isSyncReady();

        String getFrameworkSummary();

        default boolean supportsScopeManagement() {
            return false;
        }

        default boolean isBindingPending() {
            return false;
        }

        default Set<String> getGrantedScopes() {
            return Collections.emptySet();
        }

        default void requestScope(List<String> packages, ScopeRequestCallback callback) {
            if (callback != null) {
                callback.onResult(false, Collections.emptyList(), "当前环境不支持应用内申请作用域");
            }
        }
    }

    private static volatile Reader sReader;
    private static volatile UiStore sUiStore;
    private static final CopyOnWriteArraySet<UiStateListener> sUiStateListeners = new CopyOnWriteArraySet<>();

    private FeatureConfig() {
    }

    public static void setReader(Reader reader) {
        sReader = reader;
    }

    public static boolean isEnabled(String key) {
        return isEnabled(key, getDefaultValue(key));
    }

    public static boolean isEnabled(String key, boolean defaultValue) {
        Reader r = sReader;
        if (r != null) {
            try {
                return r.getBoolean(key, defaultValue);
            } catch (Throwable ignored) {
            }
        }
        return defaultValue;
    }

    public static boolean isSolutionVoiceAssistEnabled() {
        return isEnabled(KEY_SOLUTION_VOICEASSIST_ENABLED);
    }

    public static boolean isSolutionNativeEnabled() {
        return isEnabled(KEY_SOLUTION_NATIVE_ENABLED);
    }

    public static void setUiStore(UiStore store) {
        sUiStore = store;
        notifyUiStateChanged();
    }

    public static void addUiStateListener(UiStateListener listener) {
        if (listener != null) {
            sUiStateListeners.add(listener);
        }
    }

    public static void removeUiStateListener(UiStateListener listener) {
        if (listener != null) {
            sUiStateListeners.remove(listener);
        }
    }

    public static void notifyUiStateChanged() {
        for (UiStateListener listener : sUiStateListeners) {
            try {
                listener.onUiStoreStateChanged();
            } catch (Throwable ignored) {
            }
        }
    }

    public static Set<String> normalizeLibXposedGrantedScopes(List<String> rawScopes) {
        if (rawScopes == null || rawScopes.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> normalized = new LinkedHashSet<>();
        boolean hasSystemScope = false;
        for (String raw : rawScopes) {
            if (raw == null) continue;
            String pkg = raw.trim();
            if (pkg.isEmpty()) continue;
            if (SCOPE_SYSTEM_LIBXPOSED.equals(pkg)) {
                hasSystemScope = true;
            } else if (SCOPE_SYSTEM_TRADITIONAL.equals(pkg)) {
                // LibXposed API 102 中旧版 "android" 条目不会注入 system_server，
                // 跳过它以防遮蔽缺失的 "system" 作用域
                continue;
            } else {
                normalized.add(pkg);
            }
        }
        if (hasSystemScope) {
            normalized.add(SCOPE_SYSTEM_TRADITIONAL);
        }
        return normalized.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(normalized);
    }

    public static List<String> translateLibXposedRequestedScopes(
            List<String> logicalPackages,
            Set<String> grantedLogicalScopes
    ) {
        if (logicalPackages == null || logicalPackages.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> granted = grantedLogicalScopes != null ? grantedLogicalScopes : Collections.emptySet();
        List<String> result = new ArrayList<>();
        for (String raw : logicalPackages) {
            if (raw == null) continue;
            String pkg = raw.trim();
            if (pkg.isEmpty()) continue;
            boolean isSystem = SCOPE_SYSTEM_TRADITIONAL.equals(pkg) || SCOPE_SYSTEM_LIBXPOSED.equals(pkg);
            if (isSystem) {
                if (!granted.contains(SCOPE_SYSTEM_TRADITIONAL)
                        && !result.contains(SCOPE_SYSTEM_LIBXPOSED)) {
                    result.add(SCOPE_SYSTEM_LIBXPOSED);
                }
            } else if (!granted.contains(pkg) && !result.contains(pkg)) {
                result.add(pkg);
            }
        }
        return result;
    }

    public static List<String> normalizeLibXposedApprovedScopes(List<String> approved) {
        if (approved == null || approved.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>();
        for (String raw : approved) {
            if (raw == null) continue;
            String pkg = raw.trim();
            if (pkg.isEmpty()) continue;
            String mapped = SCOPE_SYSTEM_LIBXPOSED.equals(pkg) ? SCOPE_SYSTEM_TRADITIONAL : pkg;
            if (!result.contains(mapped)) {
                result.add(mapped);
            }
        }
        return result;
    }

    public static String getRequiredScopeForFeature(String key) {
        if (key == null) return null;
        switch (key) {
            case KEY_FIX_LOCK_PASSWORD:
            case KEY_FIX_TRANSITION_READY:
            case KEY_FIX_SUBSCREEN_SUPPORT:
            case KEY_FIX_FOREGROUND_COMPAT:
            case KEY_FUSION_CENTER_MAC_COMMON_PC:
            case KEY_PC_LOCKSCREEN_SUBSCREEN:
            case KEY_PC_MIRROR_WLAN_CONNECT:
            case KEY_PC_DISABLE_PROJECTION_EMBEDDING:
            case KEY_PC_UNLIMIT_SCREEN_COUNT:
            case KEY_PC_BYPASS_APPLOCK:
            case KEY_PC_BYPASS_PRIVACY_BLOCK:
                return BridgeProtocol.MIRROR_PACKAGE;
            case KEY_FIX_SYSTEM_SERVER_TASK:
            case KEY_SYSTEM_NO_KILL_ON_PROJECTION_SWITCH:
                return "android";
            case KEY_FIX_MILINK_DELETE_DEVICE:
            case KEY_INJECT_MILINK_SETTINGS:
            case KEY_UNLOCK_PAD_NATIVE_NOTIFY:
            case KEY_NATIVE_NOTIFY_BIDIRECTIONAL:
            case KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN:
            case KEY_NATIVE_NOTIFY_ALL_APPS:
                return BridgeProtocol.MILINK_PACKAGE;
            case KEY_BYPASS_VA_LOCKSCREEN:
            case KEY_BYPASS_VA_LOCKSCREEN_FOCUS:
            case KEY_FORWARD_FOCUS_ISLAND:
            case KEY_BYPASS_VA_DESKTOP_FILTER:
                return BridgeProtocol.VOICEASSIST_PACKAGE;
            case KEY_FOCUS_SYSTEMUI_ENHANCED:
                return BridgeProtocol.SYSTEMUI_PACKAGE;
            case KEY_UNLOCK_SUPER_CLIPBOARD:
                return BridgeProtocol.PHRASE_PACKAGE;
            default:
                return null;
        }
    }

    public static List<String> getRequiredScopesForFeature(String key) {
        if (KEY_UNLOCK_SUPER_CLIPBOARD.equals(key)) {
            return Collections.unmodifiableList(Arrays.asList(
                    "android",
                    BridgeProtocol.MILINK_PACKAGE,
                    BridgeProtocol.PHRASE_PACKAGE
            ));
        }
        String single = getRequiredScopeForFeature(key);
        if (single != null) {
            return Collections.singletonList(single);
        }
        return Collections.emptyList();
    }

    public static boolean uiGetBoolean(Context context, String key, boolean defaultValue) {
        UiStore s = sUiStore;
        if (s != null) {
            try {
                return s.getBoolean(key, defaultValue);
            } catch (Throwable ignored) {
            }
        }
        if (context != null) {
            try {
                SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                return prefs.getBoolean(key, defaultValue);
            } catch (Throwable ignored) {
            }
        }
        return defaultValue;
    }

    public static void uiPutBoolean(Context context, String key, boolean value) {
        UiStore s = sUiStore;
        if (s != null) {
            try {
                s.putBoolean(key, value);
                return;
            } catch (Throwable ignored) {
            }
        }
        if (context != null) {
            try {
                SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                prefs.edit().putBoolean(key, value).apply();
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean isUiSyncReady() {
        UiStore s = sUiStore;
        return s != null && s.isSyncReady();
    }

    public static String getUiFrameworkSummary() {
        UiStore s = sUiStore;
        return s != null ? s.getFrameworkSummary() : "";
    }

    public static boolean supportsUiScopeManagement() {
        UiStore s = sUiStore;
        if (s == null) return false;
        try {
            return s.supportsScopeManagement();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isUiServiceBindingPending() {
        UiStore s = sUiStore;
        if (s == null) return false;
        try {
            return s.isBindingPending();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Set<String> getUiGrantedScopes() {
        UiStore s = sUiStore;
        if (s == null) return Collections.emptySet();
        try {
            Set<String> scopes = s.getGrantedScopes();
            return scopes != null ? scopes : Collections.emptySet();
        } catch (Throwable ignored) {
            return Collections.emptySet();
        }
    }

    public static void requestUiScope(List<String> packages, ScopeRequestCallback callback) {
        UiStore s = sUiStore;
        if (s == null) {
            if (callback != null) {
                callback.onResult(false, Collections.emptyList(), "模块服务未初始化");
            }
            return;
        }
        try {
            s.requestScope(packages, callback);
        } catch (Throwable t) {
            if (callback != null) {
                callback.onResult(false, Collections.emptyList(), t.getMessage());
            }
        }
    }
}
