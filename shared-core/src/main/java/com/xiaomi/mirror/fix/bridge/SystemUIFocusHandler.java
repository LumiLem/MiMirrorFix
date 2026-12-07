package com.xiaomi.mirror.fix.bridge;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.widget.ImageView;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 运行在 com.android.systemui 进程内的超级岛 / 焦点通知增强处理器（可选作用域）：
 * 1. 当系统加载 MIUISystemUIPlugin 后，接管 FocusNotifUtils.parseFocusParam 与 FocusTemplate.showAppIcon
 * 2. 对来自 com.miui.voiceassist 的跨端转发焦点通知，还原 showSmallIcon=true 并移除兜底 profilePicture，
 *    同时在 focus_small_icon 槽位直接绘制同步来的源应用彩色图标，在不触发第三方包名 AuthManager 拦截的前提下
 *    使卡片图标位置与样式跟手机端保持一致。
 */
public final class SystemUIFocusHandler {

    private static final String TAG = "MiMirrorFix-SystemUI";
    private static final String KEY_JSON_AUTO_PROFILE = "mmfAutoProfile";

    public static final String CLS_PLUGIN_FACTORY =
            "com.android.systemui.shared.plugins.PluginInstance$PluginFactory";
    public static final String CLS_PLUGIN_INJECTOR =
            "com.miui.systemui.plugin.PluginInstanceInjector";
    public static final String CLS_ISLAND_PLUGIN_CONTROLLER =
            "com.android.systemui.statusbar.notification.DynamicIslandPluginController";
    public static final String CLS_FOCUS_TEMPLATE =
            "miui.systemui.notification.focus.template.FocusTemplate";
    public static final String CLS_FOCUS_NOTIF_UTILS =
            "miui.systemui.notification.focus.FocusNotifUtils";

    private static final Set<ClassLoader> sHookedPluginLoaders =
            Collections.synchronizedSet(new HashSet<>());

    private SystemUIFocusHandler() {
    }

    public static boolean isEnhancedModeEnabled() {
        return FocusIslandSyncHelper.isEnabled()
                && FeatureConfig.isEnabled(
                        FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED,
                        FeatureConfig.getDefaultValue(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED)
                );
    }

    public static boolean canLoadPluginClasses(ClassLoader cl) {
        if (cl == null) return false;
        try {
            Class.forName(CLS_FOCUS_TEMPLATE, false, cl);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean markPluginHooked(ClassLoader cl) {
        return cl != null && sHookedPluginLoaders.add(cl);
    }

    public static List<ClassLoader> collectLoadedPluginClassLoaders(ClassLoader sysUiCl) {
        List<ClassLoader> result = new ArrayList<>();
        if (sysUiCl == null) return result;
        try {
            Class<?> injectorCls = sysUiCl.loadClass(CLS_PLUGIN_INJECTOR);
            Field field = injectorCls.getDeclaredField("sClassLoaders");
            field.setAccessible(true);
            Object mapObj = field.get(null);
            if (mapObj instanceof Map) {
                for (Object val : ((Map<?, ?>) mapObj).values()) {
                    if (val instanceof ClassLoader && canLoadPluginClasses((ClassLoader) val)) {
                        result.add((ClassLoader) val);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    public static Method findShowAppIconMethod(Class<?> focusTemplateCls) {
        if (focusTemplateCls == null) return null;
        for (Method m : focusTemplateCls.getDeclaredMethods()) {
            if (!"showAppIcon".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 3
                    && Context.class.isAssignableFrom(params[0])
                    && ImageView.class.isAssignableFrom(params[1])
                    && StatusBarNotification.class.isAssignableFrom(params[2])) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    public static Method findParseFocusParamMethod(Class<?> focusNotifUtilsCls) {
        if (focusNotifUtilsCls == null) return null;
        for (Method m : focusNotifUtilsCls.getDeclaredMethods()) {
            if (!"parseFocusParam".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length >= 2
                    && Context.class.isAssignableFrom(params[0])
                    && StatusBarNotification.class.isAssignableFrom(params[1])
                    && JSONObject.class.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    public static void handleAfterParseFocusParam(Object sbnObj, Object jsonResult) {
        if (!isEnhancedModeEnabled()) return;
        if (!(sbnObj instanceof StatusBarNotification) || !(jsonResult instanceof JSONObject)) {
            return;
        }
        StatusBarNotification sbn = (StatusBarNotification) sbnObj;
        if (!FocusIslandSyncHelper.isForwardedFocusSbn(sbn)) {
            return;
        }
        JSONObject json = (JSONObject) jsonResult;
        if (json.optBoolean(KEY_JSON_AUTO_PROFILE, false)) {
            json.remove(KEY_JSON_AUTO_PROFILE);
            json.remove("profilePicture");
            try {
                json.put("showSmallIcon", true);
            } catch (Throwable ignored) {
            }
            Log.i(TAG, "Restored native showSmallIcon slot for forwarded focus key=" + sbn.getKey());
        }
    }

    public static boolean handleBeforeShowAppIcon(Object ctxObj, Object imageViewObj, Object sbnObj) {
        if (!isEnhancedModeEnabled()) return false;
        if (!(imageViewObj instanceof ImageView) || !(sbnObj instanceof StatusBarNotification)) {
            return false;
        }
        StatusBarNotification sbn = (StatusBarNotification) sbnObj;
        if (!FocusIslandSyncHelper.isForwardedFocusSbn(sbn)) {
            return false;
        }
        ImageView imageView = (ImageView) imageViewObj;
        Context ctx = (ctxObj instanceof Context) ? (Context) ctxObj : imageView.getContext();
        Icon appIcon = FocusIslandSyncHelper.resolveForwardedAppIcon(ctx, sbn);
        if (appIcon == null) {
            return false;
        }
        try {
            Drawable drawable = appIcon.loadDrawable(ctx != null ? ctx : imageView.getContext());
            if (drawable == null) {
                return false;
            }
            drawable.setAutoMirrored(true);
            imageView.setImageDrawable(drawable);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to bind forwarded focus small icon: " + t.getMessage());
            return false;
        }
    }
}
