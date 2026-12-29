package com.xiaomi.mirror.fix.bridge;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;

import org.json.JSONObject;

/**
 * 宿主进程与 MiMirrorFix UI 进程之间的跨进程桥接协议与权限校验工具。
 * 保持纯 Android SDK + org.json 实现，避免在宿主进程引入 Compose/Kotlin/AndroidX 依赖。
 */
public final class BridgeProtocol {

    public static final String CALL_METHOD_BRIDGE = "com.xiaomi.mirror.fix.BRIDGE_CALL";

    public static final String EXTRA_ACTION = "action";
    public static final String EXTRA_PAYLOAD = "payload";
    public static final String EXTRA_OK = "ok";
    public static final String EXTRA_DATA = "data";
    public static final String EXTRA_ERROR = "error";

    public static final String ACTION_EXTRA_INITIAL_TAB = "initial_tab";
    public static final int TAB_NOTIFICATION = 0;
    public static final int TAB_INTERCONNECT = 1;
    public static final int TAB_MODULE = 2;

    public static final String PKG_LIBXPOSED = "com.xiaomi.mirror.fix.libxposed";
    public static final String PKG_TRADITIONAL = "com.xiaomi.mirror.fix.traditional";
    public static final String UI_ACTIVITY_CLASS = "com.xiaomi.mirror.fix.ui.MainActivity";
    public static final String LAUNCHER_ALIAS_CLASS = "com.xiaomi.mirror.fix.LauncherAlias";

    public static final String MILINK_PACKAGE = "com.milink.service";
    public static final String SUB_RESULTS_AUTHORITY = "com.xiaomi.dist.notification.SubResultsProvider";
    public static final String VOICEASSIST_PACKAGE = "com.miui.voiceassist";
    public static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    public static final String MIRROR_PACKAGE = "com.xiaomi.mirror";
    public static final String PHRASE_PACKAGE = "com.miui.phrase";

    public static final String[] MILINK_AUTHORITIES = new String[]{
            "com.milink.data.SettingSearchProvider",
            "com.milink.service.mirrorservice"
    };

    // SubResultsProvider 运行在 com.milink.crossdeviceservice 进程但 exported=false；
    // 外部 UI 先经由已导出的 SettingSearchProvider 进入宿主机同 UID，再由 MilinkBridgeHandler 内部转发到 SubResultsProvider
    public static final String[] MILINK_NOTIF_AUTHORITIES = new String[]{
            "com.milink.data.SettingSearchProvider",
            "com.milink.service.mirrorservice",
            SUB_RESULTS_AUTHORITY
    };

    public static final String[] VOICEASSIST_AUTHORITIES = new String[]{
            "com.xiaomi.SpeechProvider.search.VaSettingsSearchProvider",
            "com.miui.voiceassist.DeviceInfoProvider"
    };

    public static final String[] MIRROR_AUTHORITIES = new String[]{
            "com.xiaomi.mirror.apps.fileprovider",
            "com.xiaomi.mirror.callprovider"
    };

    private BridgeProtocol() {
    }

    /**
     * 严格校验跨进程调用方是否为 MiMirrorFix 自身应用，防止任意第三方应用越权访问系统开关或小爱工具。
     */
    public static boolean isAuthorizedCaller(Context context) {
        if (context == null) return false;
        int callingUid = Binder.getCallingUid();
        if (callingUid == android.os.Process.myUid()) {
            return true;
        }
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return false;
            String[] packages = pm.getPackagesForUid(callingUid);
            if (packages == null) return false;
            for (String pkg : packages) {
                if (PKG_LIBXPOSED.equals(pkg) || PKG_TRADITIONAL.equals(pkg)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static String findInstalledModulePackage(Context context, String preferredPkg) {
        if (context == null) return null;
        PackageManager pm = context.getPackageManager();
        if (pm == null) return null;
        String[] candidates = preferredPkg != null
                ? new String[]{preferredPkg, PKG_LIBXPOSED, PKG_TRADITIONAL}
                : new String[]{PKG_LIBXPOSED, PKG_TRADITIONAL};
        for (String pkg : candidates) {
            if (pkg == null) continue;
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static boolean launchControlCenter(Context context, String preferredPkg, int initialTab) {
        if (context == null) return false;
        if (preferredPkg != null && !preferredPkg.isEmpty()) {
            try {
                Intent direct = new Intent();
                direct.setClassName(preferredPkg, UI_ACTIVITY_CLASS);
                direct.putExtra(ACTION_EXTRA_INITIAL_TAB, initialTab);
                direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(direct);
                return true;
            } catch (Throwable ignored) {
            }
        }
        String pkg = findInstalledModulePackage(context, preferredPkg);
        if (pkg == null) return false;
        try {
            Intent intent = new Intent();
            intent.setClassName(pkg, UI_ACTIVITY_CLASS);
            intent.putExtra(ACTION_EXTRA_INITIAL_TAB, initialTab);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    public static PendingIntent createLaunchPendingIntent(Context context, int requestCode, Intent launch) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        if (Build.VERSION.SDK_INT >= 34) {
            int mode = Build.VERSION.SDK_INT >= 36
                    ? ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                    : ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
            Bundle opts = ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(mode)
                    .toBundle();
            return PendingIntent.getActivity(context, requestCode, launch, flags, opts);
        }
        return PendingIntent.getActivity(context, requestCode, launch, flags);
    }

    public static void appendHostRuntimeInfo(JSONObject res) {
        if (res == null) return;
        try {
            long uptimeMs = Math.max(0L, SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime());
            res.put("processStartTimeMs", System.currentTimeMillis() - uptimeMs);
        } catch (Throwable ignored) {
        }
    }

    public static Bundle okBundle(String jsonData) {
        Bundle b = new Bundle();
        b.putBoolean(EXTRA_OK, true);
        b.putString(EXTRA_DATA, jsonData != null ? jsonData : "{}");
        return b;
    }

    public static Bundle errorBundle(String message) {
        Bundle b = new Bundle();
        b.putBoolean(EXTRA_OK, false);
        b.putString(EXTRA_ERROR, message != null ? message : "unknown error");
        return b;
    }
}
