package com.xiaomi.mirror.fix.traditional;

import android.os.SystemClock;
import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.hook.HookBackend;
import com.xiaomi.mirror.fix.hook.ImeBottomHooks;
import com.xiaomi.mirror.fix.hook.MilinkHooks;
import com.xiaomi.mirror.fix.hook.MirrorHooks;
import com.xiaomi.mirror.fix.hook.PhraseHooks;
import com.xiaomi.mirror.fix.hook.SystemServerHooks;
import com.xiaomi.mirror.fix.hook.SystemUIHooks;
import com.xiaomi.mirror.fix.hook.VoiceAssistHooks;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;

public class MainHook implements IXposedHookLoadPackage {

    private static final String TAG = "[MiMirrorFix-Trad] ";
    private static final HookBackend sBackend = new TraditionalHookBackend();
    private static volatile boolean sConfigInitialized = false;
    private static volatile long sLastReloadMs = 0L;

    private static synchronized void initConfigReader() {
        if (sConfigInitialized) return;
        sConfigInitialized = true;
        try {
            final XSharedPreferences prefs = new XSharedPreferences(BridgeProtocol.PKG_TRADITIONAL, FeatureConfig.PREFS_NAME);
            prefs.makeWorldReadable();
            FeatureConfig.setReader((key, defVal) -> {
                long now = SystemClock.uptimeMillis();
                if (now - sLastReloadMs > 500L) {
                    sLastReloadMs = now;
                    try {
                        prefs.reload();
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    return prefs.getBoolean(key, defVal);
                } catch (Throwable t) {
                    return defVal;
                }
            });
            XposedBridge.log(TAG + "Initialized XSharedPreferences config reader");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "XSharedPreferences unavailable, using defaults: " + t.getMessage());
        }
    }

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) throws Throwable {
        initConfigReader();
        if (BridgeProtocol.MIRROR_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            MirrorHooks.hook(sBackend, lpparam.classLoader);
        } else if ("android".equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: android (system_server)");
            SystemServerHooks.hook(sBackend, lpparam.classLoader);
        } else if (BridgeProtocol.MILINK_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            MilinkHooks.hook(sBackend, lpparam.classLoader);
        } else if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            VoiceAssistHooks.hook(sBackend, lpparam.classLoader);
        } else if (BridgeProtocol.SYSTEMUI_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            SystemUIHooks.hook(sBackend, lpparam.classLoader);
        } else if (BridgeProtocol.PHRASE_PACKAGE.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Target loaded: " + lpparam.packageName);
            PhraseHooks.hook(sBackend, lpparam.classLoader);
        } else if (!"android".equals(lpparam.packageName)
                && !BridgeProtocol.PKG_LIBXPOSED.equals(lpparam.packageName)
                && !BridgeProtocol.PKG_TRADITIONAL.equals(lpparam.packageName)) {
            XposedBridge.log(TAG + "Potential third-party IME loaded: " + lpparam.packageName);
            ImeBottomHooks.hook(sBackend, lpparam.classLoader, lpparam.packageName);
        }
    }
}
