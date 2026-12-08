# Keep Xposed module entrypoints and LibXposed hookers if minification/R8 is enabled
-adaptresourcefilecontents META-INF/xposed/java_init.list

-keep,allowobfuscation,allowoptimization public class * extends io.github.libxposed.api.XposedModule {
    public <init>(...);
    public void onModuleLoaded(...);
    public void onPackageLoaded(...);
    public void onPackageReady(...);
    public void onSystemServerStarting(...);
    public boolean onHotReloading(...);
    public void onHotReloaded(...);
}

-keepclassmembers,allowoptimization class ** implements io.github.libxposed.api.XposedInterface$Hooker {
    public *** intercept(...);
}

-keep class com.xiaomi.mirror.fix.libxposed.LibXposedConfigApp { *; }
-keep class com.xiaomi.mirror.fix.bridge.** { *; }

-dontwarn java.lang.reflect.AnnotatedType
