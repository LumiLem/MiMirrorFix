package com.xiaomi.mirror.fix.traditional;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[MiMirrorFix-Trad] ";

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) throws Throwable {
        if (BridgeProtocol.MIRROR_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            MirrorHook.hook(lpparam.classLoader);
        } else if ("android".equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: android (system_server)");
            SystemServerHook.hook(lpparam.classLoader);
        } else if (BridgeProtocol.MILINK_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            MilinkHook.hook(lpparam.classLoader);
        } else if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            VoiceAssistHook.hook(lpparam.classLoader);
        }
    }
}
