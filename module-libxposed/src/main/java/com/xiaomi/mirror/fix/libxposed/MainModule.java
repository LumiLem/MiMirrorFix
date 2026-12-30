package com.xiaomi.mirror.fix.libxposed;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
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
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

public class MainModule extends XposedModule {

    private static final String TAG = "MiMirrorFix-LibXposed";
    private static volatile MainModule sModule;
    private static final Set<String> sHookedTargets = Collections.synchronizedSet(new HashSet<>());

    private static final class LazyHookRule {
        final String label;
        final BooleanSupplier condition;
        final Runnable installer;
        final AtomicBoolean installed = new AtomicBoolean(false);

        LazyHookRule(String label, BooleanSupplier condition, Runnable installer) {
            this.label = label;
            this.condition = condition;
            this.installer = installer;
        }
    }

    private volatile SharedPreferences remotePrefs;
    private volatile boolean configInitialized = false;
    private final CopyOnWriteArrayList<LazyHookRule> lazyRules = new CopyOnWriteArrayList<>();
    private final AtomicBoolean prefsListenerRegistered = new AtomicBoolean(false);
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
        try {
            final SharedPreferences prefs = getRemotePreferences(FeatureConfig.PREFS_NAME);
            if (prefs == null) {
                log("RemotePreferences returned null; will retry on next lifecycle callback");
                return;
            }
            this.remotePrefs = prefs;
            FeatureConfig.setReader((key, defVal) -> {
                try {
                    return prefs.getBoolean(key, defVal);
                } catch (Throwable t) {
                    return defVal;
                }
            });
            configInitialized = true;
            log("Initialized RemotePreferences config reader");
        } catch (Throwable t) {
            log("RemotePreferences unavailable, using defaults (will retry): " + t.getMessage());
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
        if (sHookedTargets.add("system")) {
            log("SystemServer starting: system (system_server)");
            SystemServerHooks.hook(new LibXposedHookBackend(this), param.getClassLoader());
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
        HookBackend backend = new LibXposedHookBackend(this);

        if (BridgeProtocol.MIRROR_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            MirrorHooks.hook(backend, classLoader);
        } else if (BridgeProtocol.MILINK_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            MilinkHooks.hook(backend, classLoader);
        } else if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            VoiceAssistHooks.hook(backend, classLoader);
        } else if (BridgeProtocol.SYSTEMUI_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            SystemUIHooks.hook(backend, classLoader);
        } else if (BridgeProtocol.PHRASE_PACKAGE.equals(packageName)) {
            log("Target loaded: " + packageName);
            PhraseHooks.hook(backend, classLoader);
        } else if (!"android".equals(packageName)
                && !"system".equals(packageName)
                && !BridgeProtocol.PKG_LIBXPOSED.equals(packageName)
                && !BridgeProtocol.PKG_TRADITIONAL.equals(packageName)) {
            log("Potential third-party IME loaded: " + packageName);
            ImeBottomHooks.hook(backend, classLoader, packageName);
        }
    }

    /**
     * 按功能开关惰性挂载 Hook：若当前开关已启用则立即安装；若关闭则零挂载，
     * 并监听 RemotePreferences 在用户开启开关后动态安装对应 Hook。
     */
    public static void runOrObserve(String label, BooleanSupplier condition, Runnable installer) {
        if (condition == null || installer == null) return;
        if (condition.getAsBoolean()) {
            try {
                installer.run();
            } catch (Throwable t) {
                log("Failed immediate hook installation (" + label + "): " + t.getMessage());
            }
            return;
        }
        MainModule mod = sModule;
        if (mod == null) {
            log("Feature disabled (" + label + ") and module unavailable; skipped.");
            return;
        }
        mod.enqueueLazyHook(label, condition, installer);
    }

    private void enqueueLazyHook(String label, BooleanSupplier condition, Runnable installer) {
        SharedPreferences prefs = this.remotePrefs;
        if (prefs == null) {
            log("Feature disabled (" + label + ") and RemotePreferences unavailable; zero hooks installed.");
            return;
        }
        LazyHookRule rule = new LazyHookRule(label, condition, installer);
        lazyRules.add(rule);
        if (prefsListenerRegistered.compareAndSet(false, true)) {
            remotePrefsListener = (changedPrefs, key) -> evaluateLazyHooks();
            prefs.registerOnSharedPreferenceChangeListener(remotePrefsListener);
        }
        log("Deferred hook (" + label + "): feature disabled, zero hooks installed.");
        // 防止在条件判断与监听器注册间隙配置已发生变更
        evaluateLazyHooks();
    }

    private void evaluateLazyHooks() {
        for (LazyHookRule rule : lazyRules) {
            boolean enabled;
            try {
                enabled = rule.condition.getAsBoolean();
            } catch (Throwable ignored) {
                enabled = false;
            }
            if (enabled && rule.installed.compareAndSet(false, true)) {
                lazyRules.remove(rule);
                Looper mainLooper = Looper.getMainLooper();
                if (mainLooper == null || Looper.myLooper() == mainLooper) {
                    installRuleNow(rule);
                } else {
                    new Handler(mainLooper).post(() -> installRuleNow(rule));
                }
            }
        }
    }

    private static void installRuleNow(LazyHookRule rule) {
        log("Feature enabled dynamically, installing hook: " + rule.label);
        try {
            rule.installer.run();
        } catch (Throwable t) {
            log("Failed dynamic hook installation (" + rule.label + "): " + t.getMessage());
        }
    }
}
