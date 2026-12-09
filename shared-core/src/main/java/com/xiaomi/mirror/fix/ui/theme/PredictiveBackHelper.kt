package com.xiaomi.mirror.fix.ui.theme

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * 动态控制 Android 14+ 系统级预测性返回动画开关（对齐 KernelSU 最佳实践）。
 */
object PredictiveBackHelper {

    const val PREFS_UI = "mimirror_ui_prefs"
    const val KEY_PREDICTIVE_BACK = "ui_predictive_back_enabled"

    @Volatile
    private var exemptionAdded = false

    @JvmStatic
    fun init(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val enabled = runCatching {
            context.getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
                .getBoolean(KEY_PREDICTIVE_BACK, true)
        }.getOrDefault(true)
        applyPredictiveBack(context, enabled)
    }

    @JvmStatic
    fun applyPredictiveBack(context: Context, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        ensureHiddenApiExemption()
        setEnableOnBackInvokedCallback(context.applicationInfo, enabled)
    }

    private fun ensureHiddenApiExemption() {
        if (exemptionAdded) return
        runCatching {
            HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/content/pm/ApplicationInfo;->setEnableOnBackInvokedCallback"
            )
            exemptionAdded = true
        }
    }

    private fun setEnableOnBackInvokedCallback(appInfo: ApplicationInfo, enable: Boolean) {
        runCatching {
            val method = ApplicationInfo::class.java.getDeclaredMethod(
                "setEnableOnBackInvokedCallback",
                Boolean::class.javaPrimitiveType
            )
            method.isAccessible = true
            method.invoke(appInfo, enable)
        }
    }
}
