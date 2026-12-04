package com.xiaomi.mirror.fix.libxposed;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentProvider;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.net.Uri;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.MilinkBridgeHandler;
import com.xiaomi.mirror.fix.bridge.MilinkSettingsEntryHelper;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

public class MilinkHooker {

    public static void hook(XposedModule module, ClassLoader cl) {
        hookDeviceItemLongClick(module, cl);
        hookBridgeProviderCall(module);
        hookSettingsEntries(module, cl);
        hookDeviceTypeNameFixes(module, cl);
    }

    private static void hookDeviceTypeNameFixes(XposedModule module, ClassLoader cl) {
        String[] targets = new String[]{
                MilinkBridgeHandler.CLS_DESKTOP_DEVICE_MGR,
                MilinkBridgeHandler.CLS_UNLOCK_MGR
        };
        for (String clsName : targets) {
            try {
                Class<?> cls = cl.loadClass(clsName);
                Method m = MilinkBridgeHandler.findGetDeviceTypeNameMethod(cls);
                if (m != null) {
                    module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                if (!chain.getArgs().isEmpty() && chain.getArg(0) instanceof Number) {
                                    return MilinkBridgeHandler.resolveDeviceTypeName(
                                            ((Number) chain.getArg(0)).intValue()
                                    );
                                }
                                return chain.proceed();
                            });
                    MainModule.log("Hooked getDeviceTypeName fix in " + clsName);
                }
            } catch (Throwable t) {
                MainModule.log("Failed to hook getDeviceTypeName in " + clsName + ": " + t.getMessage());
            }
        }
    }

    private static void hookBridgeProviderCall(XposedModule module) {
        try {
            Method callMethod = ContentProvider.class.getDeclaredMethod(
                    "call", String.class, String.class, Bundle.class
            );
            callMethod.setAccessible(true);
            module.hook(callMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        String method = (String) chain.getArgs().get(0);
                        if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                            ContentProvider provider = (ContentProvider) chain.getThisObject();
                            String arg = (String) chain.getArgs().get(1);
                            Bundle extras = (Bundle) chain.getArgs().get(2);
                            Bundle handled = MilinkBridgeHandler.handleProviderCall(provider, method, arg, extras);
                            if (handled != null) {
                                return handled;
                            }
                        }
                        return chain.proceed();
                    });
            MainModule.log("Hooked ContentProvider.call bridge in com.milink.service");
        } catch (Throwable t) {
            MainModule.log("Failed to hook ContentProvider.call in milink: " + t.getMessage());
        }
    }

    private static void hookSettingsEntries(XposedModule module, ClassLoader cl) {
        String[][] fragmentTargets = new String[][]{
                {"com.miui.circulate.world.ui.connectivitysettings.ConnectivityFragment", String.valueOf(BridgeProtocol.TAB_INTERCONNECT)},
                {"com.miui.circulate.world.ui.connectivitysettings.GeneralFragment", String.valueOf(BridgeProtocol.TAB_INTERCONNECT)},
                {"com.miui.circulate.world.ui.connectivitysettings.Notification.SendFragment", String.valueOf(BridgeProtocol.TAB_NOTIFICATION)},
                {"com.miui.circulate.world.ui.connectivitysettings.NotificationMoreFragment", String.valueOf(BridgeProtocol.TAB_NOTIFICATION)}
        };
        for (String[] pair : fragmentTargets) {
            final String clsName = pair[0];
            final int defaultTab = Integer.parseInt(pair[1]);
            try {
                Class<?> fragCls = cl.loadClass(clsName);
                try {
                    Method onCreatePref = fragCls.getDeclaredMethod("onCreatePreferences", Bundle.class, String.class);
                    onCreatePref.setAccessible(true);
                    module.hook(onCreatePref)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                Object res = chain.proceed();
                                MilinkSettingsEntryHelper.injectPreferenceEntry(
                                        chain.getThisObject(),
                                        cl,
                                        BridgeProtocol.PKG_LIBXPOSED,
                                        defaultTab,
                                        FeatureConfig.isEnabled(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, true)
                                );
                                return res;
                            });
                } catch (Throwable ignored) {
                }
                try {
                    Method onResume = fragCls.getDeclaredMethod("onResume");
                    onResume.setAccessible(true);
                    module.hook(onResume)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept(chain -> {
                                Object res = chain.proceed();
                                MilinkSettingsEntryHelper.injectPreferenceEntry(
                                        chain.getThisObject(),
                                        cl,
                                        BridgeProtocol.PKG_LIBXPOSED,
                                        defaultTab,
                                        FeatureConfig.isEnabled(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, true)
                                );
                                return res;
                            });
                } catch (Throwable ignored) {
                }
                MainModule.log("Hooked settings entry in " + clsName);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 为“设备互联”设置界面中的已允许设备项增加长按删除功能
     * Hook 目标：miuix.preference.CheckBoxPreference.onBindViewHolder
     * 仅当 preference 为 DeviceCheckBoxPreference 时激活长按弹窗
     */
    private static void hookDeviceItemLongClick(XposedModule module, ClassLoader cl) {
        try {
            Class<?> prefClass = cl.loadClass("miuix.preference.CheckBoxPreference");
            Method targetMethod = null;
            for (Method m : prefClass.getDeclaredMethods()) {
                if ("onBindViewHolder".equals(m.getName()) && m.getParameterTypes().length == 1) {
                    targetMethod = m;
                    break;
                }
            }

            if (targetMethod == null) {
                MainModule.log("Failed to find onBindViewHolder method on CheckBoxPreference");
                return;
            }

            targetMethod.setAccessible(true);

            Method getTitleMethod = prefClass.getMethod("getTitle");
            getTitleMethod.setAccessible(true);

            Method getKeyMethod = prefClass.getMethod("getKey");
            getKeyMethod.setAccessible(true);

            Method getParentMethod;
            try {
                getParentMethod = prefClass.getMethod("getParent");
                getParentMethod.setAccessible(true);
            } catch (Throwable ignored) {
                getParentMethod = null;
            }
            final Method finalGetParentMethod = getParentMethod;

            module.hook(targetMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result = chain.proceed();
                    Object preference = chain.getThisObject();
                    if (preference == null) return result;

                    // 仅拦截互联设备列表项 (DeviceCheckBoxPreference)
                    String prefClassName = preference.getClass().getName();
                    if (!"com.miui.circulate.world.ui.connectivitysettings.device.DeviceCheckBoxPreference".equals(prefClassName)) {
                        return result;
                    }

                    Object holder = chain.getArgs().get(0);
                    if (holder == null) return result;

                    View itemView = findItemView(holder);
                    if (itemView == null) return result;

                    itemView.setOnLongClickListener(v -> {
                        if (!FeatureConfig.isEnabled(FeatureConfig.KEY_FIX_MILINK_DELETE_DEVICE, true)) {
                            return false;
                        }
                        try {
                            // 1. 触发系统触觉震动反馈
                            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

                            Context context = v.getContext();
                            Activity activity = findActivity(context);

                            // 2. 获取当前设备名称和唯一标识 deviceId
                            CharSequence title = (CharSequence) getTitleMethod.invoke(preference);
                            String deviceName = title != null ? title.toString() : "未知设备";
                            String deviceId = (String) getKeyMethod.invoke(preference);

                            if (deviceId == null || deviceId.isEmpty()) {
                                return false;
                            }

                            // 3. 动态获取当前业务特征 featureName (兼容手机单页、平板/折叠屏分栏 Fragment 及通知流转页)
                            final String targetFeature = resolveFeatureName(activity);
                            final Context dialogContext = activity != null ? activity : context;

                            // 4. 弹出统一视觉风格的确认删除对话框
                            showDeleteConfirmDialog(dialogContext, cl, deviceName, () -> {
                                try {
                                    Bundle extras = new Bundle();
                                    extras.putString("deviceId", deviceId);

                                    // 调用系统 SettingsProvider 原生 deleteDevice 接口
                                    context.getContentResolver().call(
                                            Uri.parse("content://com.milink.settingsprovider/deviceInfo"),
                                            "deleteDevice",
                                            targetFeature,
                                            extras
                                    );

                                    // 动态从列表 UI 中移除/隐藏该项
                                    hideOrRemovePreference(preference, itemView, finalGetParentMethod);

                                    Toast.makeText(context, "已删除设备: " + deviceName, Toast.LENGTH_SHORT).show();
                                    MainModule.log("Successfully deleted device: " + deviceId + " (" + deviceName + ") for feature: " + targetFeature);
                                } catch (Throwable t) {
                                    MainModule.log("Failed to delete device: " + t.getMessage());
                                    Toast.makeText(context, "删除失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                                }
                            });

                            return true;
                        } catch (Throwable t) {
                            MainModule.log("Error in onLongClick: " + t.getMessage());
                            return false;
                        }
                    });

                    return result;
                });

            MainModule.log("Hooked miuix.preference.CheckBoxPreference for DeviceCheckBoxPreference deletion");
        } catch (Throwable t) {
            MainModule.log("Failed to hook DeviceCheckBoxPreference: " + t.getMessage());
        }
    }

    private static String resolveFeatureName(Activity activity) {
        if (activity != null) {
            if (activity.getIntent() != null) {
                String extraKey = activity.getIntent().getStringExtra("extra_pref_key");
                if (extraKey != null && extraKey.startsWith("text_pref_key_")) {
                    return extraKey.substring(14);
                }
            }

            // 平板/折叠屏分栏模式 (ConnectivityActivity 内嵌 GeneralFragment) 参数在 Fragment arguments 中
            String fragmentFeature = resolveFeatureFromFragments(activity);
            if (fragmentFeature != null) {
                return fragmentFeature;
            }

            if (activity.getClass().getName().endsWith("FeatureNotificationActivity")) {
                return "share_notification";
            }
        }
        return "share_launcher";
    }

    private static String resolveFeatureFromFragments(Activity activity) {
        try {
            Method getSfm = activity.getClass().getMethod("getSupportFragmentManager");
            Object fm = getSfm.invoke(activity);
            if (fm == null) return null;

            Method getFragments = fm.getClass().getMethod("getFragments");
            List<?> fragments = (List<?>) getFragments.invoke(fm);
            if (fragments == null) return null;

            String fallback = null;
            for (Object frag : fragments) {
                if (frag == null) continue;
                try {
                    Method getArgs = frag.getClass().getMethod("getArguments");
                    Bundle args = (Bundle) getArgs.invoke(frag);
                    if (args != null) {
                        String extraKey = args.getString("extra_pref_key");
                        if (extraKey != null && extraKey.startsWith("text_pref_key_")) {
                            String feature = extraKey.substring(14);
                            Method isVisible = frag.getClass().getMethod("isVisible");
                            if (Boolean.TRUE.equals(isVisible.invoke(frag))) {
                                return feature;
                            }
                            fallback = feature;
                        }
                    }
                } catch (Throwable ignored) {}
            }
            return fallback;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void hideOrRemovePreference(Object preference, View itemView, Method getParentMethod) {
        try {
            Object parent = getParentMethod != null ? getParentMethod.invoke(preference) : null;
            if (parent != null) {
                try {
                    for (Method m : parent.getClass().getMethods()) {
                        if ("removePreference".equals(m.getName()) && m.getParameterTypes().length == 1) {
                            m.setAccessible(true);
                            m.invoke(parent, preference);
                            return;
                        }
                    }
                } catch (Throwable ignored) {}

                // R8 混淆模式下 Preference.setVisible(boolean) 与 DeviceCategory.setVisible(boolean) 均保持未混淆
                if ("com.miui.circulate.world.ui.connectivitysettings.device.DeviceCategory".equals(parent.getClass().getName())) {
                    try {
                        Method parentSetVisible = parent.getClass().getMethod("setVisible", boolean.class);
                        parentSetVisible.setAccessible(true);
                        parentSetVisible.invoke(parent, false);
                    } catch (Throwable ignored) {}
                }
            }

            Method setVisible = preference.getClass().getMethod("setVisible", boolean.class);
            setVisible.setAccessible(true);
            setVisible.invoke(preference, false);
        } catch (Throwable t) {
            itemView.setVisibility(View.GONE);
        }
    }

    private static View findItemView(Object holder) {
        Class<?> clazz = holder.getClass();
        while (clazz != null && clazz != Object.class) {
            try {
                Field f = clazz.getDeclaredField("itemView");
                f.setAccessible(true);
                View v = (View) f.get(holder);
                if (v != null) return v;
            } catch (Throwable ignored) {}
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    private static void showDeleteConfirmDialog(Context context, ClassLoader hostCl, String deviceName, Runnable onConfirm) {
        String title = "删除设备";
        String message = "确定要删除设备「" + deviceName + "」吗？\n删除后如需再次使用，重新连接即可恢复。";

        DialogInterface.OnClickListener cancelListener = (dialog, which) -> dialog.dismiss();
        DialogInterface.OnClickListener confirmListener = (dialog, which) -> {
            dialog.dismiss();
            if (onConfirm != null) onConfirm.run();
        };

        // 优先使用宿主内 MIUIX 原生 AlertDialog.Builder（适配 HyperOS 4 及旧版 R8 混淆变体）
        ClassLoader[] loaders = new ClassLoader[]{context.getClassLoader(), hostCl};
        Class<?> builderClass = findMiuixBuilderClass(loaders);

        if (builderClass != null) {
            try {
                Object builder = builderClass.getConstructor(Context.class).newInstance(context);

                boolean configured = applyAlertParamsDirectly(builder, title, message, cancelListener, confirmListener);
                if (!configured) {
                    configured = applyBuilderMethodsFallback(builderClass, builder, title, message, cancelListener, confirmListener);
                }

                if (configured) {
                    Method createMethod = findCreateMethod(builderClass);
                    Object dialog = createMethod != null ? createMethod.invoke(builder) : null;
                    if (dialog != null) {
                        Method showMethod = dialog.getClass().getMethod("show");
                        showMethod.invoke(dialog);

                        try {
                            Method getButtonMethod = dialog.getClass().getMethod("getButton", int.class);
                            Button positiveBtn = (Button) getButtonMethod.invoke(dialog, DialogInterface.BUTTON_POSITIVE);
                            if (positiveBtn != null) {
                                positiveBtn.setTextColor(0xFFF44336);
                            }
                        } catch (Throwable ignored) {}
                        return;
                    }
                }
            } catch (Throwable t) {
                MainModule.log("Failed to show miuix dialog, falling back to AOSP dialog: " + t.getMessage());
            }
        }

        // 回退到系统标准 AlertDialog
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, which) -> {
                    if (onConfirm != null) onConfirm.run();
                })
                .create();
        dialog.show();

        try {
            Button positiveBtn = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            if (positiveBtn != null) {
                positiveBtn.setTextColor(0xFFF44336);
            }
        } catch (Throwable ignored) {}
    }

    private static Class<?> findMiuixBuilderClass(ClassLoader[] loaders) {
        String[] knownNames = new String[]{
                "miuix.appcompat.app.AlertDialog$Builder",
                "miuix.appcompat.app.u$a",
                "miuix.appcompat.app.t$a"
        };
        for (ClassLoader cl : loaders) {
            if (cl == null) continue;
            for (String name : knownNames) {
                try {
                    Class<?> cls = cl.loadClass(name);
                    if (isValidAlertDialogBuilder(cls)) return cls;
                } catch (Throwable ignored) {}
            }
            for (char c = 'a'; c <= 'z'; c++) {
                try {
                    Class<?> cls = cl.loadClass("miuix.appcompat.app." + c + "$a");
                    if (isValidAlertDialogBuilder(cls)) return cls;
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static boolean isValidAlertDialogBuilder(Class<?> cls) {
        if (cls == null) return false;
        try {
            cls.getConstructor(Context.class);
        } catch (Throwable t) {
            return false;
        }
        for (Field f : cls.getDeclaredFields()) {
            if (f.getType().getName().endsWith("AlertController$AlertParams")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 直接填充 AlertController$AlertParams 字段，彻底规避不同版本 R8 混淆导致的 Builder 方法名漂移问题
     */
    private static boolean applyAlertParamsDirectly(
            Object builder,
            String title,
            String message,
            DialogInterface.OnClickListener cancelListener,
            DialogInterface.OnClickListener confirmListener
    ) {
        try {
            Object alertParams = null;
            for (Field f : builder.getClass().getDeclaredFields()) {
                if (f.getType().getName().endsWith("AlertController$AlertParams")) {
                    f.setAccessible(true);
                    alertParams = f.get(builder);
                    break;
                }
            }
            if (alertParams == null) return false;

            Class<?> paramsClass = alertParams.getClass();
            setField(paramsClass, alertParams, "mTitle", title);
            setField(paramsClass, alertParams, "mMessage", message);
            setField(paramsClass, alertParams, "mNegativeButtonText", "取消");
            setField(paramsClass, alertParams, "mNegativeButtonListener", cancelListener);
            setField(paramsClass, alertParams, "mPositiveButtonText", "删除");
            setField(paramsClass, alertParams, "mPositiveButtonListener", confirmListener);
            setField(paramsClass, alertParams, "mCancelable", true);
            return true;
        } catch (Throwable t) {
            MainModule.log("Direct AlertParams injection failed: " + t.getMessage());
            return false;
        }
    }

    private static void setField(Class<?> clazz, Object target, String fieldName, Object value) throws Exception {
        Class<?> cur = clazz;
        while (cur != null && cur != Object.class) {
            try {
                Field f = cur.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }

    private static boolean applyBuilderMethodsFallback(
            Class<?> builderClass,
            Object builder,
            String title,
            String message,
            DialogInterface.OnClickListener cancelListener,
            DialogInterface.OnClickListener confirmListener
    ) {
        try {
            Method setTitle = findMethod(builderClass, new String[]{"setTitle", "C", "z"}, CharSequence.class);
            Method setMessage = findMethod(builderClass, new String[]{"setMessage", "p", "m"}, CharSequence.class);
            Method setNegative = findMethod(builderClass, new String[]{"setNegativeButton", "s", "p"}, CharSequence.class, DialogInterface.OnClickListener.class);
            Method setPositive = findMethod(builderClass, new String[]{"setPositiveButton", "y", "v"}, CharSequence.class, DialogInterface.OnClickListener.class);
            if (setTitle == null || setMessage == null || setNegative == null || setPositive == null) {
                return false;
            }
            setTitle.invoke(builder, title);
            setMessage.invoke(builder, message);
            setNegative.invoke(builder, "取消", cancelListener);
            setPositive.invoke(builder, "删除", confirmListener);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static Method findCreateMethod(Class<?> builderClass) {
        Method directCreate = findMethod(builderClass, new String[]{"create", "a"});
        if (directCreate != null && Dialog.class.isAssignableFrom(directCreate.getReturnType())) {
            return directCreate;
        }
        for (Method m : builderClass.getMethods()) {
            if (m.getParameterTypes().length == 0 && Dialog.class.isAssignableFrom(m.getReturnType())) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findMethod(Class<?> clazz, String[] candidateNames, Class<?>... paramTypes) {
        for (String name : candidateNames) {
            try {
                Method m = clazz.getMethod(name, paramTypes);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {}
        }
        return null;
    }

    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
