package com.xiaomi.mirror.fix.libxposed;

import android.util.Log;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;

public class MainModule extends XposedModule {

    private static final String TAG = "MiMirrorFix-LibXposed";

    public MainModule() {
        super();
    }

    public static void log(String msg) {
        Log.i(TAG, msg);
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        super.onPackageLoaded(param);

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
        }
    }
}
