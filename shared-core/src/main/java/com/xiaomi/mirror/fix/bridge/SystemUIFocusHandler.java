package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.View;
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
    public static final String CLS_MODULE_VIEW_HOLDER_EXT =
            "miui.systemui.notification.focus.moduleV3.ext.ModuleViewHolderExtKt";
    public static final String CLS_MODULE_TINY_IM_HOLDER =
            "miui.systemui.notification.focus.moduleV3.ModuleTinyImageTextImViewHolder";
    public static final String CLS_MODULE_IM_HOLDER =
            "miui.systemui.notification.focus.moduleV3.ModuleImageTextImViewHolder";
    public static final String CLS_ISLAND_ICON_VIEW_HOLDER =
            "miui.systemui.dynamicisland.module.IslandIconViewHolder";
    public static final String CLS_PLUGIN_R_ID =
            "com.android.systemui.miui.notification.R$id";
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

    public static Method findModuleV3ShowAppIconMethod(Class<?> extCls) {
        if (extCls == null) return null;
        for (Method m : extCls.getDeclaredMethods()) {
            if (!"showAppIcon".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 4
                    && ImageView.class.isAssignableFrom(params[0])
                    && StatusBarNotification.class.isAssignableFrom(params[1])
                    && params[2] == String.class
                    && Context.class.isAssignableFrom(params[3])) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    public static Method findIslandSetAppIconMethod(Class<?> holderCls) {
        if (holderCls == null) return null;
        for (Method m : holderCls.getDeclaredMethods()) {
            if (!"setAppIcon".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1
                    && "com.android.systemui.plugins.miui.dynamicisland.DynamicIslandData"
                            .equals(params[0].getName())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    public static Method findShowProfilePictureMethod(Class<?> holderCls) {
        if (holderCls == null) return null;
        for (Method m : holderCls.getDeclaredMethods()) {
            if (!"showProfilePicture".equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 2
                    && StatusBarNotification.class.isAssignableFrom(params[1])) {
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
        ImageView imageView = (ImageView) imageViewObj;
        Context ctx = (ctxObj instanceof Context) ? (Context) ctxObj : imageView.getContext();
        return bindForwardedAppIcon(ctx, imageView, (StatusBarNotification) sbnObj);
    }

    public static void handleAfterModuleV3ShowAppIcon(
            Object imageViewObj,
            Object sbnObj,
            Object pkgObj,
            Object ctxObj
    ) {
        if (!isEnhancedModeEnabled()) return;
        if (!(imageViewObj instanceof ImageView) || !(sbnObj instanceof StatusBarNotification)) {
            return;
        }
        ImageView imageView = (ImageView) imageViewObj;
        String explicitPkg = (pkgObj instanceof String) ? (String) pkgObj : null;
        if (explicitPkg != null && !explicitPkg.isEmpty()
                && !BridgeProtocol.VOICEASSIST_PACKAGE.equals(explicitPkg)
                && imageView.getVisibility() == View.VISIBLE) {
            return;
        }
        Context ctx = (ctxObj instanceof Context) ? (Context) ctxObj : imageView.getContext();
        if (bindForwardedAppIcon(ctx, imageView, (StatusBarNotification) sbnObj)) {
            Log.i(TAG, "Bound forwarded app icon for v3 focus key="
                    + ((StatusBarNotification) sbnObj).getKey());
        }
    }

    public static void handleAfterIslandSetAppIcon(Object holderObj, Object islandDataObj) {
        if (!isEnhancedModeEnabled() || holderObj == null || islandDataObj == null) {
            return;
        }
        try {
            Object moduleObj = invokeNoArg(holderObj, "getModule");
            String module = (moduleObj instanceof String) ? (String) moduleObj : null;
            if ("moduleImageText_1".equals(module)
                    || "moduleImageText_3".equals(module)
                    || "modulePicSmallIsland".equals(module)
                    || "moduleCombinePic".equals(module)) {
                return;
            }

            Object appIconField = readField(holderObj, "appIcon");
            if (!(appIconField instanceof ImageView)) {
                return;
            }
            ImageView appIconView = (ImageView) appIconField;

            Object extrasObj = invokeNoArg(islandDataObj, "getExtras");
            if (!(extrasObj instanceof Bundle)) {
                return;
            }
            Bundle extras = (Bundle) extrasObj;
            StatusBarNotification sbn = extractSbn(extras);
            if (!FocusIslandSyncHelper.isForwardedFocusSbn(sbn)) {
                return;
            }

            String pkgName = extras.getString("miui.pkg.name", "");
            boolean needsRebind = pkgName.isEmpty()
                    || BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkgName)
                    || appIconView.getDrawable() == null;
            if (!needsRebind) {
                return;
            }

            Object ctxObj = invokeNoArg(holderObj, "getContext");
            Context ctx = (ctxObj instanceof Context) ? (Context) ctxObj : appIconView.getContext();
            if (bindForwardedAppIcon(ctx, appIconView, sbn)) {
                Object containerObj = readField(holderObj, "iconContainer");
                if (containerObj instanceof View) {
                    ((View) containerObj).setVisibility(View.VISIBLE);
                }
                Log.i(TAG, "Bound forwarded app icon for island key=" + sbn.getKey());
            }
        } catch (Throwable t) {
            Log.w(TAG, "handleAfterIslandSetAppIcon failed: " + t.getMessage());
        }
    }

    public static void handleAfterShowImProfilePicture(Object holderObj, Object templateObj, Object sbnObj) {
        if (!isEnhancedModeEnabled() || holderObj == null || !(sbnObj instanceof StatusBarNotification)) {
            return;
        }
        StatusBarNotification sbn = (StatusBarNotification) sbnObj;
        if (!FocusIslandSyncHelper.isForwardedFocusSbn(sbn)) {
            return;
        }
        try {
            Object viewObj = invokeNoArg(holderObj, "getView");
            if (!(viewObj instanceof View)) {
                return;
            }
            View rootView = (View) viewObj;
            Object ctxObj = invokeNoArg(holderObj, "getCtx");
            Context ctx = (ctxObj instanceof Context) ? (Context) ctxObj : rootView.getContext();

            Object chatInfo = (templateObj != null) ? invokeNoArg(templateObj, "getChatInfo") : null;
            String appIconPkg = null;
            String picProfile = null;
            String picProfileDark = null;
            if (chatInfo != null) {
                Object p = invokeNoArg(chatInfo, "getAppIconPkg");
                if (p instanceof String) appIconPkg = (String) p;
                Object pp = invokeNoArg(chatInfo, "getPicProfile");
                if (pp instanceof String) picProfile = (String) pp;
                Object ppd = invokeNoArg(chatInfo, "getPicProfileDark");
                if (ppd instanceof String) picProfileDark = (String) ppd;
            }

            ClassLoader pluginCl = holderObj.getClass().getClassLoader();
            int appIconId = resolvePluginViewId(pluginCl, rootView, "focus_app_icon");
            if (appIconId != 0) {
                View appIconView = rootView.findViewById(appIconId);
                if (appIconView instanceof ImageView) {
                    ImageView iv = (ImageView) appIconView;
                    boolean needsBadge = appIconPkg == null
                            || appIconPkg.isEmpty()
                            || BridgeProtocol.VOICEASSIST_PACKAGE.equals(appIconPkg)
                            || iv.getDrawable() == null;
                    if (needsBadge) {
                        bindForwardedAppIcon(ctx, iv, sbn);
                    }
                }
            }

            int profileId = resolvePluginViewId(pluginCl, rootView, "focus_profile");
            if (profileId != 0) {
                View profileView = rootView.findViewById(profileId);
                if (profileView instanceof ImageView) {
                    ImageView iv = (ImageView) profileView;
                    boolean hasCustomProfilePic = hasPicInBundle(sbn, picProfile)
                            || hasPicInBundle(sbn, picProfileDark);
                    if (!hasCustomProfilePic && (iv.getDrawable() == null
                            || appIconPkg == null
                            || appIconPkg.isEmpty()
                            || BridgeProtocol.VOICEASSIST_PACKAGE.equals(appIconPkg))) {
                        bindForwardedAppIcon(ctx, iv, sbn);
                    }
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "handleAfterShowImProfilePicture failed: " + t.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private static boolean hasPicInBundle(StatusBarNotification sbn, String key) {
        if (sbn == null || key == null || key.isEmpty()) return false;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return false;
        Bundle pics = n.extras.getBundle("miui.focus.pics");
        if (pics == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return pics.getParcelable(key, Icon.class) != null;
        }
        return pics.getParcelable(key) != null;
    }

    @SuppressWarnings("deprecation")
    private static StatusBarNotification extractSbn(Bundle extras) {
        if (extras == null) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return extras.getParcelable("miui.sbn", StatusBarNotification.class);
        }
        return extras.getParcelable("miui.sbn");
    }

    private static int resolvePluginViewId(ClassLoader cl, View rootView, String name) {
        if (cl != null) {
            try {
                Class<?> rIdCls = Class.forName(CLS_PLUGIN_R_ID, false, cl);
                Field f = rIdCls.getField(name);
                return f.getInt(null);
            } catch (Throwable ignored) {
            }
        }
        try {
            return rootView.getResources().getIdentifier(
                    name, "id", rootView.getContext().getPackageName());
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static Object invokeNoArg(Object target, String methodName) {
        if (target == null) return null;
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(methodName);
                m.setAccessible(true);
                return m.invoke(target);
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static Object readField(Object target, String fieldName) {
        if (target == null) return null;
        for (Class<?> c = target.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static boolean bindForwardedAppIcon(Context ctx, ImageView imageView, StatusBarNotification sbn) {
        if (imageView == null || sbn == null || !FocusIslandSyncHelper.isForwardedFocusSbn(sbn)) {
            return false;
        }
        Context effectiveCtx = ctx != null ? ctx : imageView.getContext();
        Icon appIcon = FocusIslandSyncHelper.resolveForwardedAppIcon(effectiveCtx, sbn);
        if (appIcon == null) {
            return false;
        }
        try {
            Drawable drawable = appIcon.loadDrawable(effectiveCtx);
            if (drawable == null) {
                return false;
            }
            drawable.setAutoMirrored(true);
            imageView.setVisibility(View.VISIBLE);
            imageView.setImageDrawable(drawable);
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to bind forwarded focus small icon: " + t.getMessage());
            return false;
        }
    }
}
