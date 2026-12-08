# Keep Traditional Xposed entrypoints and bridge handlers if minification/R8 is enabled
-keep class com.xiaomi.mirror.fix.traditional.MainHook { *; }
-keep class com.xiaomi.mirror.fix.traditional.TraditionalConfigApp { *; }
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keep class * extends de.robv.android.xposed.XC_MethodHook { *; }
-keep class com.xiaomi.mirror.fix.bridge.** { *; }

-dontwarn de.robv.android.xposed.**
