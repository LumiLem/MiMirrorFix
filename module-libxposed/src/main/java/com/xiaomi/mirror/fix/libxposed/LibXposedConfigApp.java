package com.xiaomi.mirror.fix.libxposed;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.ui.theme.PredictiveBackHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
    private volatile boolean serviceBindSettled = false;
    private SharedPreferences localPrefs;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        PredictiveBackHelper.init(this);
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

            @Override
            public boolean supportsScopeManagement() {
                return xposedService != null;
            }

            @Override
            public boolean isBindingPending() {
                return xposedService == null && !serviceBindSettled;
            }

            @Override
            public Set<String> getGrantedScopes() {
                return readScopes(xposedService);
            }

            @Override
            public void requestScope(List<String> packages, FeatureConfig.ScopeRequestCallback callback) {
                LibXposedConfigApp.this.requestScope(packages, callback);
            }
        });

        try {
            XposedServiceHelper.registerListener(this);
        } catch (Throwable t) {
            serviceBindSettled = true;
            Log.w(TAG, "registerListener failed: " + t.getMessage());
        }
        // XposedService 为异步绑定；若短时间内未回调说明模块未在框架启用，结束绑定过渡态以展示引导
        mainHandler.postDelayed(() -> {
            if (!serviceBindSettled) {
                serviceBindSettled = true;
                FeatureConfig.notifyUiStateChanged();
            }
        }, 600L);
    }

    @Override
    public void onServiceBind(XposedService service) {
        xposedService = service;
        serviceBindSettled = true;
        syncAllToRemote(service);
        mainHandler.post(FeatureConfig::notifyUiStateChanged);
    }

    @Override
    public void onServiceDied(XposedService service) {
        if (xposedService == service) {
            xposedService = null;
            serviceBindSettled = true;
            mainHandler.post(FeatureConfig::notifyUiStateChanged);
        }
    }

    private Set<String> readScopes(XposedService svc) {
        if (svc == null) return Collections.emptySet();
        try {
            List<String> scope = svc.getScope();
            if (scope == null || scope.isEmpty()) return Collections.emptySet();
            return Collections.unmodifiableSet(new LinkedHashSet<>(scope));
        } catch (Throwable t) {
            Log.w(TAG, "getScope failed: " + t.getMessage());
            return Collections.emptySet();
        }
    }

    private void requestScope(List<String> packages, FeatureConfig.ScopeRequestCallback callback) {
        XposedService svc = xposedService;
        if (svc == null) {
            postScopeResult(callback, false, Collections.emptyList(), "未绑定 XposedService，请先在 LSPosed 中启用本模块");
            return;
        }
        Set<String> granted = readScopes(svc);
        List<String> missing = new ArrayList<>();
        if (packages != null) {
            for (String raw : packages) {
                if (raw == null) continue;
                String pkg = raw.trim();
                if (!pkg.isEmpty() && !granted.contains(pkg) && !missing.contains(pkg)) {
                    missing.add(pkg);
                }
            }
        }
        if (missing.isEmpty()) {
            postScopeResult(callback, true, new ArrayList<>(granted), null);
            return;
        }
        try {
            svc.requestScope(missing, new XposedService.OnScopeEventListener() {
                @Override
                public void onScopeRequestApproved(List<String> approved) {
                    List<String> list = new ArrayList<>();
                    if (approved != null) {
                        for (String item : approved) {
                            if (item != null && !item.trim().isEmpty()) {
                                list.add(item);
                            }
                        }
                    }
                    syncAllToRemote(svc);
                    mainHandler.post(FeatureConfig::notifyUiStateChanged);
                    postScopeResult(callback, true, list, null);
                }

                @Override
                public void onScopeRequestFailed(String message) {
                    String err = (message != null && !message.trim().isEmpty())
                            ? message
                            : "LSPosed 作用域申请未通过";
                    postScopeResult(callback, false, Collections.emptyList(), err);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "requestScope failed: " + t.getMessage());
            postScopeResult(callback, false, Collections.emptyList(), t.getMessage());
        }
    }

    private void postScopeResult(
            FeatureConfig.ScopeRequestCallback callback,
            boolean ok,
            List<String> approved,
            String error
    ) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onResult(ok, approved, error));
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
