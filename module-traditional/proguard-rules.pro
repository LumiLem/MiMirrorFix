# Keep Traditional Xposed entrypoints and bridge handlers when R8 minification is enabled
-keep class com.xiaomi.mirror.fix.traditional.MainHook { *; }
-keep class com.xiaomi.mirror.fix.traditional.TraditionalConfigApp { *; }
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keep class * extends de.robv.android.xposed.XC_MethodHook { *; }
-keepclassmembers class * extends de.robv.android.xposed.XC_MethodHook {
    protected void beforeHookedMethod(...);
    protected void afterHookedMethod(...);
    protected java.lang.Object replaceHookedMethod(...);
}
-keep class com.xiaomi.mirror.fix.bridge.** { *; }
-keep class com.xiaomi.mirror.fix.hook.** { *; }

-dontwarn de.robv.android.xposed.**
