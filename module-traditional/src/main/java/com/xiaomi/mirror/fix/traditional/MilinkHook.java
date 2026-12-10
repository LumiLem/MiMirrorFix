package com.xiaomi.mirror.fix.traditional;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentProvider;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import com.xiaomi.mirror.fix.bridge.BridgeProtocol;
import com.xiaomi.mirror.fix.bridge.FeatureConfig;
import com.xiaomi.mirror.fix.bridge.MilinkBridgeHandler;
import com.xiaomi.mirror.fix.bridge.MilinkNotificationHelper;
import com.xiaomi.mirror.fix.bridge.MilinkSettingsEntryHelper;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

public class MilinkHook {

    private static final String TAG = "[MiMirrorFix-Milink] ";

    public static void hook(ClassLoader cl) {
        hookDeviceItemLongClick(cl);
        hookBridgeProviderCall(cl);
        hookSettingsEntries(cl);
        hookDeviceTypeNameFixes(cl);
        hookNativeNotifications(cl);
    }

    private static void hookNativeNotifications(ClassLoader cl) {
        // 1. 平板隐藏跨设备通知设置入口放开（兼容 18.2+ z(Context) 与旧版 y(Context)）
        try {
            Class<?> cls = cl.loadClass(MilinkNotificationHelper.CLS_CONNECTIVITY_HELPER);
            for (String methodName : MilinkNotificationHelper.CONNECTIVITY_GATE_METHOD_CANDIDATES) {
                try {
                    Method m = cls.getDeclaredMethod(methodName, Context.class);
                    if (m.getReturnType() != boolean.class) continue;
                    XposedHelpers.findAndHookMethod(cls, methodName, Context.class, new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            boolean orig = Boolean.TRUE.equals(param.getResult());
                            if (MilinkNotificationHelper.shouldRevealSettingsOnTablet(orig)) {
                                param.setResult(false);
                            }
                        }
                    });
                    XposedBridge.log(TAG + "Hooked ConnectivityHelper." + methodName);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }

        // 2. 平板近场接收开关
        try {
            Class<?> cls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_TRANS_SETTING);
            XposedHelpers.findAndHookMethod(cls, "isPadSwitchEnabled", Context.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    boolean orig = Boolean.TRUE.equals(param.getResult());
                    param.setResult(MilinkNotificationHelper.isPadReceiveSwitchAllowed(
                            (Context) param.args[0], orig));
                }
            });
            XposedBridge.log(TAG + "Hooked NotificationTransSetting.isPadSwitchEnabled");
        } catch (Throwable ignored) {
        }

        // 3. 订阅 / 退订云端失败本地成功兜底（兼容 18.x SubscribeController 与 17.x NotificationSubscribeManger）
        for (String cbClsName : new String[]{
                MilinkNotificationHelper.CLS_SUBSCRIBE_CALLBACK_1,
                MilinkNotificationHelper.CLS_SUBSCRIBE_CALLBACK_2,
                MilinkNotificationHelper.CLS_NOTIF_SUBSCRIBE_CB1_LEGACY,
                MilinkNotificationHelper.CLS_NOTIF_SUBSCRIBE_CB2_LEGACY
        }) {
            try {
                Class<?> cbCls = cl.loadClass(cbClsName);
                XposedHelpers.findAndHookMethod(cbCls, "onFailure", int.class, String.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (MilinkNotificationHelper.shouldFallbackSubscribeCloudFailure()
                                && MilinkNotificationHelper.invokeCloudCallbackSuccessFallback(param.thisObject)) {
                            param.setResult(null);
                        }
                    }
                });
                XposedBridge.log(TAG + "Hooked cloud failure fallback in " + cbClsName);
            } catch (Throwable ignored) {
            }
        }

        // 4. LyraDiscover：平板本机能力兜底 + 双向发现过滤增补
        try {
            Class<?> lyraCls = cl.loadClass(MilinkNotificationHelper.CLS_LYRA_DISCOVER);
            Class<?> snCls = cl.loadClass("com.xiaomi.continuity.ServiceName");
            XposedHelpers.findAndHookMethod(lyraCls, "isLocalServiceDataSupport", snCls, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    boolean orig = Boolean.TRUE.equals(param.getResult());
                    if (!orig && MilinkNotificationHelper.canFallbackLocalServiceSupport(param.thisObject)) {
                        param.setResult(true);
                    }
                }
            });
            XposedHelpers.findAndHookMethod(lyraCls, "startDiscovery", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    MilinkNotificationHelper.addPadFilterOnStartDiscovery(param.thisObject, cl);
                }
            });
            XposedBridge.log(TAG + "Hooked LyraDiscover");
        } catch (Throwable ignored) {
        }

        // 5. 双向发现 UI 过滤放行 & 近场 WLAN 双向直连
        try {
            Class<?> uiMgrCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_DEVICE_MANAGER_UI);
            Class<?> devCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFI_DEVICE);
            XposedHelpers.findAndHookMethod(uiMgrCls, "t", devCls, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (MilinkNotificationHelper.isNativeNotifyUnlockedForCurrentDevice()
                            && FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BIDIRECTIONAL, false)) {
                        param.setResult(false);
                    }
                }
            });
        } catch (Throwable ignored) {
        }
        try {
            Class<?> helperCls = cl.loadClass(MilinkNotificationHelper.CLS_NEARBY_DEVICE_HELPER);
            XposedHelpers.findAndHookMethod(helperCls, "isNearbyWlanSupported", int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args != null && param.args.length > 0
                            && param.args[0] instanceof Number
                            && MilinkNotificationHelper.shouldOverrideNearbyWlanSupported(((Number) param.args[0]).intValue())) {
                        param.setResult(true);
                    }
                }
            });
        } catch (Throwable ignored) {
        }
        try {
            Class<?> listenerCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_TRANS_DEVICE_LISTENER);
            Class<?> sfCls = cl.loadClass("com.xiaomi.continuity.networking.ServiceFilter");
            XposedHelpers.findAndHookMethod(listenerCls, "lambda$registerServiceListener$0", sfCls, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    MilinkNotificationHelper.injectPhoneFilterToTransListener(param.args[0]);
                }
            });
        } catch (Throwable ignored) {
        }

        // 6. 发送端：去除亮屏解锁限制 + 第三方常驻条抑制 + 缺失标题/正文补全
        try {
            Class<?> handlerCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFICATION_HANDLER);
            try {
                XposedHelpers.findAndHookMethod(handlerCls, "isNotificationValid",
                        StatusBarNotification.class, new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam param) {
                                if (Boolean.TRUE.equals(param.getResult())) {
                                    return;
                                }
                                if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, false)) {
                                    Boolean bypassed = MilinkNotificationHelper.evaluateNotificationValidBypassLockScreen(
                                            param.thisObject,
                                            (StatusBarNotification) param.args[0]);
                                    if (bypassed != null) {
                                        param.setResult(bypassed);
                                    }
                                }
                            }
                        });
                XposedBridge.log(TAG + "Hooked NotificationHandler.isNotificationValid");
            } catch (Throwable ignored) {
            }
            Class<?> subInfoCls = cl.loadClass(MilinkNotificationHelper.CLS_DEVICE_SUB_INFO);
            XposedHelpers.findAndHookMethod(handlerCls, "isDeviceSupported",
                    StatusBarNotification.class, subInfoCls, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_BYPASS_LOCKSCREEN, false)) {
                                Boolean bypassed = MilinkNotificationHelper.evaluateDeviceSupportedBypassLockScreen(
                                        param.thisObject,
                                        (StatusBarNotification) param.args[0],
                                        param.args[1]);
                                if (bypassed != null) {
                                    param.setResult(bypassed);
                                }
                            }
                        }
                    });
            XposedBridge.log(TAG + "Hooked NotificationHandler.isDeviceSupported");
            try {
                Class<?> respCls = cl.loadClass("com.xiaomi.dist.notification.common.cloud.data.ResponseBody");
                XposedHelpers.findAndHookMethod(handlerCls, "lambda$onResponse$3",
                        respCls, String.class, String.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) {
                                if (MilinkNotificationHelper.shouldIgnoreCloudUnsubscribeResponse(param.args[0])) {
                                    param.setResult(null);
                                }
                            }
                        });
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        try {
            Class<?> filterCls = cl.loadClass(MilinkNotificationHelper.CLS_APP_NOTIFICATION_FILTER);
            Field ctxField = filterCls.getDeclaredField("mContext");
            ctxField.setAccessible(true);
            XposedHelpers.findAndHookMethod(filterCls, "filter", StatusBarNotification.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    if (!Boolean.TRUE.equals(param.getResult())) {
                        Context ctx = (Context) ctxField.get(param.thisObject);
                        StatusBarNotification sbn = (StatusBarNotification) param.args[0];
                        if (MilinkNotificationHelper.shouldSkipUnknownOngoing(ctx, cl, sbn)) {
                            param.setResult(true);
                        }
                    }
                }
            });
        } catch (Throwable ignored) {
        }
        try {
            Class<?> builderCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFICATION_BUILDER);
            Field ctxField = builderCls.getDeclaredField("mContext");
            ctxField.setAccessible(true);
            Class<?> tdCls = cl.loadClass("com.xiaomi.continuity.networking.TrustedDeviceInfo");
            XposedHelpers.findAndHookMethod(builderCls, "buildNotificationMessage",
                    StatusBarNotification.class, String.class, tdCls, String.class, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            Context ctx = (Context) ctxField.get(param.thisObject);
                            MilinkNotificationHelper.ensureNotificationBuildExtrasSafe(
                                    ctx, (StatusBarNotification) param.args[0]);
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            String targetDeviceId = (String) param.args[1];
                            MilinkNotificationHelper.cacheBuiltNotificationMessage(
                                    targetDeviceId,
                                    (StatusBarNotification) param.args[0],
                                    param.getResult());
                        }
                    });
        } catch (Throwable ignored) {
        }
        try {
            Class<?> cloudCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIFICATION_TO_CLOUD_CLIENT);
            Field ctxField = cloudCls.getDeclaredField("mContext");
            ctxField.setAccessible(true);
            Class<?> cbCls = cl.loadClass("com.xiaomi.dist.notification.common.cloud.NetworkHelper$ResponseCallback");
            final ThreadLocal<Boolean> redirected = new ThreadLocal<>();
            final ThreadLocal<Boolean> deferredCallback = new ThreadLocal<>();
            XposedHelpers.findAndHookMethod(cloudCls, "sendMessageToCloud",
                    String.class, String.class, String.class, String.class, cbCls, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                            Context ctx = (Context) ctxField.get(param.thisObject);
                            String targetDeviceId = (String) param.args[1];
                            String pkgName = (String) param.args[3];
                            if (MilinkNotificationHelper.tryRedirectCloudNotifyToLocal(
                                    ctx, cl, targetDeviceId, pkgName)) {
                                XposedBridge.log(TAG + "Redirected non-whitelist notification to Continuity noti_post: " + pkgName);
                                redirected.set(Boolean.TRUE);
                                param.setResult(null);
                            } else {
                                redirected.remove();
                                if (param.args.length > 4) {
                                    Object wrapped = MilinkNotificationHelper.wrapCloudSendCallback(
                                            ctx, targetDeviceId, pkgName, param.args[4]);
                                    if (wrapped != null) {
                                        param.args[4] = wrapped;
                                        deferredCallback.set(Boolean.TRUE);
                                    } else {
                                        deferredCallback.remove();
                                    }
                                }
                            }
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                            if (Boolean.TRUE.equals(redirected.get())) {
                                redirected.remove();
                                deferredCallback.remove();
                                return;
                            }
                            boolean deferred = Boolean.TRUE.equals(deferredCallback.get());
                            deferredCallback.remove();
                            if (deferred) {
                                return;
                            }
                            Context ctx = (Context) ctxField.get(param.thisObject);
                            String targetDeviceId = (String) param.args[1];
                            String pkgName = (String) param.args[3];
                            MilinkNotificationHelper.recordOutgoingCloudMessage(
                                    ctx, targetDeviceId, pkgName, param.getThrowable());
                        }
                    });
            XposedBridge.log(TAG + "Hooked NotificationToCloudClient.sendMessageToCloud");
        } catch (Throwable ignored) {
        }
        try {
            Class<?> mgrCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_TRANS_MANAGER);
            Class<?> msgCls = cl.loadClass("com.xiaomi.dist.notification.common.data.NotificationMessage");
            final ThreadLocal<Boolean> redirectFlag = new ThreadLocal<>();
            XposedHelpers.findAndHookMethod(mgrCls, "transNotification",
                    String.class, msgCls, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            redirectFlag.set(MilinkNotificationHelper.isRedirectTransActive());
                        }

                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            boolean redirect = Boolean.TRUE.equals(redirectFlag.get());
                            redirectFlag.remove();
                            MilinkNotificationHelper.recordOutgoingTransFromHook(
                                    param.thisObject,
                                    (String) param.args[0],
                                    param.args[1],
                                    redirect,
                                    param.getThrowable()
                            );
                        }
                    });
            XposedBridge.log(TAG + "Hooked NotifTransManager.transNotification for history tracking");
        } catch (Throwable ignored) {
        }
        for (String msgServerClsName : new String[]{
                MilinkNotificationHelper.CLS_NOTIF_SVC_MESSAGE,
                MilinkNotificationHelper.CLS_NOTIF_SVC_MESSAGE_SERVER_LEGACY
        }) {
            final boolean isLegacyServer = MilinkNotificationHelper.CLS_NOTIF_SVC_MESSAGE_SERVER_LEGACY.equals(msgServerClsName);
            try {
                Class<?> msgServerCls = cl.loadClass(msgServerClsName);
                Field ctxField = msgServerCls.getDeclaredField("mContext");
                ctxField.setAccessible(true);
                Class<?> msgDataCls = cl.loadClass("com.xiaomi.continuity.messagecenter.MessageData");
                XposedHelpers.findAndHookMethod(msgServerCls, "handleOnSubscribe",
                        String.class, String.class, msgDataCls, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                                String topicName = (String) param.args[1];
                                if ("notifi_trans".equals(topicName)) {
                                    Context ctx = (Context) ctxField.get(param.thisObject);
                                    String senderDeviceId = (String) param.args[0];
                                    if (MilinkNotificationHelper.handleIncomingContinuityMessage(
                                            ctx, cl, senderDeviceId, param.thisObject, param.args[2], isLegacyServer)) {
                                        param.setResult(null);
                                    }
                                }
                            }
                        });
                XposedBridge.log(TAG + "Hooked Continuity message handler in " + msgServerClsName);
            } catch (Throwable ignored) {
            }
        }

        // 7. 破除 6 应用白名单限制：防止查询退订自定义包名 & 接收端放行 UNKNOWN 包名 + 本机应用图标
        try {
            Class<?> scCls = cl.loadClass(MilinkNotificationHelper.CLS_SUBSCRIBE_CONTROLLER);
            Class<?> cbCls = cl.loadClass(MilinkNotificationHelper.CLS_I_SUBSCRIBE_RESULT);
            XposedHelpers.findAndHookMethod(scCls, "querySubscribeInfo", String.class, cbCls, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)
                            && MilinkNotificationHelper.performExtendedQuerySubscribeInfo(
                            param.thisObject, (String) param.args[0], param.args[1])) {
                        param.setResult(null);
                    }
                }
            });
        } catch (Throwable ignored) {
        }
        try {
            Class<?> subMgrCls = cl.loadClass(MilinkNotificationHelper.CLS_NOTIF_SUBSCRIBE_MGR_LEGACY);
            Class<?> cbClsLegacy = cl.loadClass(MilinkNotificationHelper.CLS_I_SUBSCRIBE_RESULT_LEGACY);
            XposedHelpers.findAndHookMethod(subMgrCls, "querySubscription", String.class, cbClsLegacy, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)
                            && MilinkNotificationHelper.performLegacyExtendedQuerySubscription(
                            param.thisObject, (String) param.args[0], param.args[1])) {
                        param.setResult(null);
                    }
                }
            });
            XposedBridge.log(TAG + "Hooked legacy NotificationSubscribeManger.querySubscription");
        } catch (Throwable ignored) {
        }
        for (String procClsName : new String[]{
                MilinkNotificationHelper.CLS_NOTIFICATION_PROCESSOR,
                MilinkNotificationHelper.CLS_NOTIFICATION_PROCESSOR_LEGACY
        }) {
            try {
                Class<?> procCls = cl.loadClass(procClsName);
                Class<?> msgCls = cl.loadClass("com.xiaomi.dist.notification.common.data.NotificationMessage");
                XposedHelpers.findAndHookMethod(procCls, "getNotificationShowType", msgCls, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        int orig = ((Number) param.getResult()).intValue();
                        param.setResult(MilinkNotificationHelper.resolveExtendedShowTypeAfter(
                                param.thisObject, param.args[0], orig));
                    }
                });
                XposedBridge.log(TAG + "Hooked NotificationProcessor.getNotificationShowType in " + procClsName);
                break;
            } catch (Throwable ignored) {
            }
        }
        for (String displayClsName : new String[]{
                MilinkNotificationHelper.CLS_NOTIFICATION_CONTROLLER,
                MilinkNotificationHelper.CLS_NOTIFICATION_PRESENTER_LEGACY
        }) {
            try {
                Class<?> ctrlCls = cl.loadClass(displayClsName);
                Field ctxField = ctrlCls.getDeclaredField("mContext");
                ctxField.setAccessible(true);
                XposedHelpers.findAndHookMethod(ctrlCls, "createNotificationExtras",
                        Bitmap.class, boolean.class, String.class, new XC_MethodHook() {
                            @Override
                            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                                if (MilinkNotificationHelper.isNativeNotifyUnlockedForCurrentDevice()
                                        && FeatureConfig.isEnabled(FeatureConfig.KEY_NATIVE_NOTIFY_ALL_APPS, true)) {
                                    Context ctx = (Context) ctxField.get(param.thisObject);
                                    String pkg = (String) param.args[2];
                                    Bitmap customBmp = MilinkNotificationHelper.resolveThirdPartyAppIconBitmap(ctx, pkg);
                                    if (customBmp != null) {
                                        param.args[0] = customBmp;
                                    }
                                }
                            }
                        });
                break;
            } catch (Throwable ignored) {
            }
        }
    }

    private static void hookDeviceTypeNameFixes(ClassLoader cl) {
        String[] targets = new String[]{
                MilinkBridgeHandler.CLS_DESKTOP_DEVICE_MGR,
                MilinkBridgeHandler.CLS_UNLOCK_MGR
        };
        for (String clsName : targets) {
            try {
                Class<?> cls = cl.loadClass(clsName);
                Method m = MilinkBridgeHandler.findGetDeviceTypeNameMethod(cls);
                if (m != null) {
                    XposedBridge.hookMethod(m, new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            if (param.args != null && param.args.length > 0 && param.args[0] instanceof Number) {
                                param.setResult(MilinkBridgeHandler.resolveDeviceTypeName(
                                        ((Number) param.args[0]).intValue()
                                ));
                            }
                        }
                    });
                    XposedBridge.log(TAG + "Hooked getDeviceTypeName fix in " + clsName);
                }
            } catch (Throwable t) {
                XposedBridge.log(TAG + "Failed to hook getDeviceTypeName in " + clsName + ": " + t.getMessage());
            }
        }
    }

    private static void hookBridgeProviderCall(ClassLoader cl) {
        try {
            XposedHelpers.findAndHookMethod(
                    ContentProvider.class,
                    "call",
                    String.class,
                    String.class,
                    Bundle.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            String method = (String) param.args[0];
                            if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                                Bundle handled = MilinkBridgeHandler.handleProviderCall(
                                        (ContentProvider) param.thisObject,
                                        method,
                                        (String) param.args[1],
                                        (Bundle) param.args[2]
                                );
                                if (handled != null) {
                                    param.setResult(handled);
                                }
                            }
                        }
                    }
            );
            XposedBridge.log(TAG + "Hooked ContentProvider.call bridge in com.milink.service");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook ContentProvider.call in milink: " + t.getMessage());
        }
        try {
            Class<?> subProviderCls = cl.loadClass(MilinkNotificationHelper.CLS_SUB_RESULTS_PROVIDER);
            XposedHelpers.findAndHookMethod(
                    subProviderCls,
                    "call",
                    String.class,
                    String.class,
                    Bundle.class,
                    new XC_MethodHook() {
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param) {
                            String method = (String) param.args[0];
                            if (BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
                                Bundle handled = MilinkBridgeHandler.handleProviderCall(
                                        (ContentProvider) param.thisObject,
                                        method,
                                        (String) param.args[1],
                                        (Bundle) param.args[2]
                                );
                                if (handled != null) {
                                    param.setResult(handled);
                                }
                            }
                        }
                    }
            );
            XposedBridge.log(TAG + "Hooked SubResultsProvider.call bridge in com.milink.service");
        } catch (Throwable ignored) {
        }
    }

    private static void hookSettingsEntries(ClassLoader cl) {
        for (MilinkSettingsEntryHelper.EntryTarget target : MilinkSettingsEntryHelper.ENTRY_TARGETS) {
            try {
                Class<?> fragCls = cl.loadClass(target.fragmentClass);
                try {
                    XposedHelpers.findAndHookMethod(
                            fragCls,
                            "onCreatePreferences",
                            Bundle.class,
                            String.class,
                            new XC_MethodHook() {
                                @Override
                                protected void afterHookedMethod(MethodHookParam param) {
                                    MilinkSettingsEntryHelper.injectPreferenceEntry(
                                            param.thisObject,
                                            cl,
                                            BridgeProtocol.PKG_TRADITIONAL,
                                            target,
                                            FeatureConfig.isEnabled(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, true)
                                    );
                                }
                            }
                    );
                } catch (Throwable ignored) {
                }
                try {
                    XposedHelpers.findAndHookMethod(
                            fragCls,
                            "onResume",
                            new XC_MethodHook() {
                                @Override
                                protected void afterHookedMethod(MethodHookParam param) {
                                    MilinkSettingsEntryHelper.injectPreferenceEntry(
                                            param.thisObject,
                                            cl,
                                            BridgeProtocol.PKG_TRADITIONAL,
                                            target,
                                            FeatureConfig.isEnabled(FeatureConfig.KEY_INJECT_MILINK_SETTINGS, true)
                                    );
                                }
                            }
                    );
                } catch (Throwable ignored) {
                }
                XposedBridge.log(TAG + "Hooked settings entry in " + target.fragmentClass);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * 为“设备互联”设置界面中的已允许设备项增加长按删除功能
     * Hook 目标：miuix.preference.CheckBoxPreference.onBindViewHolder
     * 仅当 preference 为 DeviceCheckBoxPreference 时激活长按弹窗
     */
    private static void hookDeviceItemLongClick(ClassLoader cl) {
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
                XposedBridge.log(TAG + "Failed to find onBindViewHolder method on CheckBoxPreference");
                return;
            }

            XposedBridge.hookMethod(targetMethod, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    Object preference = param.thisObject;
                    if (preference == null) return;

                    // 仅拦截互联设备列表项 (DeviceCheckBoxPreference)
                    String prefClassName = preference.getClass().getName();
                    if (!"com.miui.circulate.world.ui.connectivitysettings.device.DeviceCheckBoxPreference".equals(prefClassName)) {
                        return;
                    }

                    Object holder = param.args[0];
                    if (holder == null) return;

                    View itemView = (View) XposedHelpers.getObjectField(holder, "itemView");
                    if (itemView == null) return;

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
                            CharSequence title = (CharSequence) XposedHelpers.callMethod(preference, "getTitle");
                            String deviceName = title != null ? title.toString() : "未知设备";
                            String deviceId = (String) XposedHelpers.callMethod(preference, "getKey");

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
                                    hideOrRemovePreference(preference, itemView);

                                    Toast.makeText(context, "已删除设备: " + deviceName, Toast.LENGTH_SHORT).show();
                                    XposedBridge.log(TAG + "Successfully deleted device: " + deviceId + " (" + deviceName + ") for feature: " + targetFeature);
                                } catch (Throwable t) {
                                    XposedBridge.log(TAG + "Failed to delete device: " + t.getMessage());
                                    Toast.makeText(context, "删除失败: " + t.getMessage(), Toast.LENGTH_SHORT).show();
                                }
                            });

                            return true;
                        } catch (Throwable t) {
                            XposedBridge.log(TAG + "Error in onLongClick: " + t.getMessage());
                            return false;
                        }
                    });
                }
            });

            XposedBridge.log(TAG + "Hooked miuix.preference.CheckBoxPreference for DeviceCheckBoxPreference deletion");
        } catch (Throwable t) {
            XposedBridge.log(TAG + "Failed to hook DeviceCheckBoxPreference: " + t.getMessage());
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

    private static void hideOrRemovePreference(Object preference, View itemView) {
        try {
            Object parent = XposedHelpers.callMethod(preference, "getParent");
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

                if ("com.miui.circulate.world.ui.connectivitysettings.device.DeviceCategory".equals(parent.getClass().getName())) {
                    try {
                        XposedHelpers.callMethod(parent, "setVisible", false);
                    } catch (Throwable ignored) {}
                }
            }

            XposedHelpers.callMethod(preference, "setVisible", false);
        } catch (Throwable t) {
            itemView.setVisibility(View.GONE);
        }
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
                XposedBridge.log(TAG + "Failed to show miuix dialog, falling back to AOSP dialog: " + t.getMessage());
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
            XposedBridge.log(TAG + "Direct AlertParams injection failed: " + t.getMessage());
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
