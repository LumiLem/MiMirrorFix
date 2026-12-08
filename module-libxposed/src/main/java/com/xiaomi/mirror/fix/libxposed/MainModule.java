package com.xiaomi.mirror.fix.libxposed;

import android.content.SharedPreferences;
import android.util.Log;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.SystemUIFocusHandler;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainModule extends XposedModule {

    private static final String TAG = "MiMirrorFix-LibXposed";
    private static volatile XposedModule sModule;
    private static final Set<String> sHookedTargets = Collections.synchronizedSet(new HashSet<>());

    private volatile SharedPreferences remotePrefs;
    private volatile boolean configInitialized = false;
    private final AtomicBoolean systemUiHooksInstalled = new AtomicBoolean(false);
    // 强引用保持监听器，避免 SharedPreferences 内部 WeakHashMap 提前回收导致动态挂载失效
    @SuppressWarnings("FieldCanBeLocal")
    private SharedPreferences.OnSharedPreferenceChangeListener remotePrefsListener;

    public MainModule() {
        super();
    }

    public static void log(String msg) {
        Log.i(TAG, msg);
        XposedModule module = sModule;
        if (module != null) {
            try {
                module.log(Log.INFO, TAG, msg);
            } catch (Throwable ignored) {
            }
        }
    }

    private synchronized void initConfigReader() {
        sModule = this;
        if (configInitialized) return;
        configInitialized = true;
        try {
            final SharedPreferences prefs = getRemotePreferences(FeatureConfig.PREFS_NAME);
            this.remotePrefs = prefs;
            FeatureConfig.setReader((key, defVal) -> {
                if (prefs == null) return defVal;
                try {
                    return prefs.getBoolean(key, defVal);
                } catch (Throwable t) {
                    return defVal;
                }
            });
            log("Initialized RemotePreferences config reader");
        } catch (Throwable t) {
            log("RemotePreferences unavailable, using defaults: " + t.getMessage());
        }
    }

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        super.onModuleLoaded(param);
        initConfigReader();
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        super.onSystemServerStarting(param);
        initConfigReader();
        if (sHookedTargets.add("android")) {
            log("SystemServer starting: android (system_server)");
            SystemServerHooker.hook(this, param.getClassLoader());
        }
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        super.onPackageLoaded(param);
        initConfigReader();

        if (!param.isFirstPackage()) {
            return;
        }
        String packageName = param.getPackageName();
        if (!sHookedTargets.add(packageName)) {
            return;
        }
        ClassLoader classLoader = param.getDefaultClassLoader();

        if (BridgeProtocol.MIRROR_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            MirrorHooker.hook(this, classLoader);
        } else if (BridgeProtocol.MILINK_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            MilinkHooker.hook(this, classLoader);
        } else if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            VoiceAssistHooker.hook(this, classLoader);
        } else if (BridgeProtocol.SYSTEMUI_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            installOrObserveSystemUiHook(classLoader);
        }
    }

    private void installOrObserveSystemUiHook(ClassLoader sysUiCl) {
        if (SystemUIFocusHandler.isEnhancedModeEnabled()) {
            if (systemUiHooksInstalled.compareAndSet(false, true)) {
                SystemUIHooker.hook(this, sysUiCl);
            }
            return;
        }
        SharedPreferences prefs = this.remotePrefs;
        if (prefs == null) {
            log("SystemUI loaded with enhanced mode disabled and RemotePreferences unavailable; skip SystemUI hooks.");
            return;
        }
        remotePrefsListener = (changedPrefs, key) -> {
            if ((key == null
                    || FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED.equals(key)
                    || FeatureConfig.KEY_FORWARD_FOCUS_ISLAND.equals(key))
                    && SystemUIFocusHandler.isEnhancedModeEnabled()
                    && systemUiHooksInstalled.compareAndSet(false, true)) {
                log("Enhanced focus mode enabled dynamically, installing SystemUI hooks");
                SystemUIHooker.hook(MainModule.this, sysUiCl);
            }
        };
        prefs.registerOnSharedPreferenceChangeListener(remotePrefsListener);
        log("SystemUI enhanced mode disabled; registered lazy listener (zero hooks installed)");
    }
}
