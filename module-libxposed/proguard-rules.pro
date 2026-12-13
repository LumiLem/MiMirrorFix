# Keep Xposed module entrypoints and LibXposed hookers when R8 minification is enabled
-adaptresourcefilecontents META-INF/xposed/java_init.list

-keep,allowoptimization public class * extends io.github.libxposed.api.XposedModule {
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
-keep class com.xiaomi.mirror.fix.hook.** { *; }

-dontwarn io.github.libxposed.annotation.**
-dontwarn java.lang.reflect.AnnotatedType
