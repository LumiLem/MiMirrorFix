package com.xiaomi.mirror.fix.libxposed;

import android.content.SharedPreferences;
import android.util.Log;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;

public class MainModule extends XposedModule {

    private static final String TAG = "MiMirrorFix-LibXposed";
    private static volatile boolean sConfigInitialized = false;

    public MainModule() {
        super();
    }

    public static void log(String msg) {
        Log.i(TAG, msg);
    }

    private void initConfigReader() {
        if (sConfigInitialized) return;
        sConfigInitialized = true;
        try {
            final SharedPreferences remotePrefs = getRemotePreferences(FeatureConfig.PREFS_NAME);
            FeatureConfig.setReader((key, defVal) -> {
                if (remotePrefs == null) return defVal;
                try {
                    return remotePrefs.getBoolean(key, defVal);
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
    public void onPackageLoaded(PackageLoadedParam param) {
        super.onPackageLoaded(param);
        initConfigReader();

        String packageName = param.getPackageName();
        ClassLoader classLoader = param.getDefaultClassLoader();

        if (BridgeProtocol.MIRROR_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            MirrorHooker.hook(this, classLoader);
        } else if ("android".equals(packageName)) {
            log("Target loaded: android (system_server)");
            SystemServerHooker.hook(this, classLoader);
        } else if (BridgeProtocol.MILINK_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            MilinkHooker.hook(this, classLoader);
        } else if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            VoiceAssistHooker.hook(this, classLoader);
        } else if (BridgeProtocol.SYSTEMUI_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            SystemUIHooker.hook(this, classLoader);
        }
    }
}
