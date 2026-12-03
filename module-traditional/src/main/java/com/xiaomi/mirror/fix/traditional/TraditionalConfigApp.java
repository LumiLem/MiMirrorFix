package com.xiaomi.mirror.fix.traditional;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import com.xiaomi.mirror.fix.bridge.FeatureConfig;

/**
 * 传统 Xposed API 82 UI 进程配置宿主管家：
 * 优先打开 LSPosed MODE_WORLD_READABLE 共享配置文件以供宿主 XSharedPreferences 读取，
 * 未启用模块时安全回退至 MODE_PRIVATE，确保控制台永不崩溃。
 */
public class TraditionalConfigApp extends Application {

    private static final int MODE_WORLD_READABLE_LEGACY = 0x0001;

    private volatile SharedPreferences activePrefs;
    private volatile boolean worldReadableAvailable;

    @Override
    public void onCreate() {
        super.onCreate();
        initPrefs();

        FeatureConfig.setUiStore(new FeatureConfig.UiStore() {
            @Override
            public boolean getBoolean(String key, boolean defaultValue) {
                SharedPreferences p = ensurePrefs();
                return p != null ? p.getBoolean(key, defaultValue) : defaultValue;
            }

            @Override
            public void putBoolean(String key, boolean value) {
                SharedPreferences p = ensurePrefs();
                if (p != null) {
                    p.edit().putBoolean(key, value).apply();
                }
            }

            @Override
            public boolean isSyncReady() {
                ensurePrefs();
                return worldReadableAvailable;
            }

            @Override
            public String getFrameworkSummary() {
                ensurePrefs();
                return worldReadableAvailable
                        ? "Traditional Xposed API 82 (New XSharedPreferences 已就绪)"
                        : "Traditional Xposed API 82 (未开启世界可读，请在 LSPosed 启用模块后重启本应用)";
            }
        });
    }

    @SuppressWarnings("deprecation")
    private synchronized void initPrefs() {
        try {
            activePrefs = getSharedPreferences(FeatureConfig.PREFS_NAME, MODE_WORLD_READABLE_LEGACY);
            worldReadableAvailable = true;
        } catch (SecurityException ignored) {
            activePrefs = getSharedPreferences(FeatureConfig.PREFS_NAME, Context.MODE_PRIVATE);
            worldReadableAvailable = false;
        } catch (Throwable ignored) {
            activePrefs = getSharedPreferences(FeatureConfig.PREFS_NAME, Context.MODE_PRIVATE);
            worldReadableAvailable = false;
        }
    }

    private SharedPreferences ensurePrefs() {
        if (activePrefs == null) {
            initPrefs();
        }
        return activePrefs;
    }
}
