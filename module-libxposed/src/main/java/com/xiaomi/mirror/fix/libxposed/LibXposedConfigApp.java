package com.xiaomi.mirror.fix.libxposed;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/**
 * LibXposed UI 进程配置宿主管家：
 * 将界面开关写入本地 SharedPreferences 的同时，经由 XposedService#getRemotePreferences
 * 实时同步给所有已勾选作用域的系统与应用进程（含 android / system_server）。
 */
public class LibXposedConfigApp extends Application implements XposedServiceHelper.OnServiceListener {

    private static final String TAG = "MiMirrorFix-LibXposedApp";

    private volatile XposedService xposedService;
    private SharedPreferences localPrefs;

    @Override
    public void onCreate() {
        super.onCreate();
        localPrefs = getSharedPreferences(FeatureConfig.PREFS_NAME, Context.MODE_PRIVATE);

        FeatureConfig.setUiStore(new FeatureConfig.UiStore() {
            @Override
            public boolean getBoolean(String key, boolean defaultValue) {
                return localPrefs.getBoolean(key, defaultValue);
            }

            @Override
            public void putBoolean(String key, boolean value) {
                localPrefs.edit().putBoolean(key, value).apply();
                syncSingleKey(key, value);
            }

            @Override
            public boolean isSyncReady() {
                return xposedService != null;
            }

            @Override
            public String getFrameworkSummary() {
                XposedService svc = xposedService;
                if (svc == null) return "未绑定 XposedService（请在 LSPosed 中启用模块）";
                return svc.getFrameworkName() + " " + svc.getFrameworkVersion()
                        + " (API " + svc.getApiVersion() + ")";
            }
        });

        try {
            XposedServiceHelper.registerListener(this);
        } catch (Throwable t) {
            Log.w(TAG, "registerListener failed: " + t.getMessage());
        }
    }

    @Override
    public void onServiceBind(XposedService service) {
        xposedService = service;
        syncAllToRemote(service);
    }

    @Override
    public void onServiceDied(XposedService service) {
        if (xposedService == service) {
            xposedService = null;
        }
    }

    private void syncSingleKey(String key, boolean value) {
        XposedService svc = xposedService;
        if (svc == null) return;
        try {
            SharedPreferences remote = svc.getRemotePreferences(FeatureConfig.PREFS_NAME);
            if (remote != null) {
                remote.edit().putBoolean(key, value).apply();
            }
        } catch (Throwable t) {
            Log.w(TAG, "syncSingleKey failed for " + key + ": " + t.getMessage());
        }
    }

    private void syncAllToRemote(XposedService svc) {
        try {
            SharedPreferences remote = svc.getRemotePreferences(FeatureConfig.PREFS_NAME);
            if (remote == null) return;
            SharedPreferences.Editor editor = remote.edit();
            for (String key : FeatureConfig.ALL_KEYS) {
                editor.putBoolean(key, localPrefs.getBoolean(key, FeatureConfig.getDefaultValue(key)));
            }
            editor.commit();
        } catch (Throwable t) {
            Log.w(TAG, "syncAllToRemote failed: " + t.getMessage());
        }
    }
}
