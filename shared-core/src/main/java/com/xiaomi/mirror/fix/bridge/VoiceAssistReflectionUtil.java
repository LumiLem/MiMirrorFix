package com.xiaomi.mirror.fix.bridge;

import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;

import com.xiaomi.mirror.fix.hook.ObfuscatedClassResolver;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 超级小爱 (com.miui.voiceassist) 反射定位、协程调用、规则序列化与设备名解析工具。
 */
final class VoiceAssistReflectionUtil {

    private static volatile String sCachedNativeDeviceName = "";

    private VoiceAssistReflectionUtil() {
    }

    static Method findGetActiveRulesMethod(Class<?> subStoreCls) {
        if (subStoreCls == null) return null;
        try {
            Method m = subStoreCls.getDeclaredMethod("getActiveRules", String.class);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Method findOnNotificationPostedMethod(Class<?> listenerCls) {
        return findNotificationListenerCallbackMethod(listenerCls, "onNotificationPosted");
    }

    static Method findOnNotificationRemovedMethod(Class<?> listenerCls) {
        return findNotificationListenerCallbackMethod(listenerCls, "onNotificationRemoved");
    }

    static Method findHandleNotificationPostedMethod(Class<?> listenerCls) {
        if (listenerCls == null) return null;
        try {
            Method exact = listenerCls.getDeclaredMethod("p", StatusBarNotification.class);
            if (exact.getReturnType() == void.class
                    && !Modifier.isStatic(exact.getModifiers())
                    && !exact.isSynthetic()
                    && !exact.isBridge()) {
                exact.setAccessible(true);
                return exact;
            }
        } catch (NoSuchMethodException ignored) {
        }
        Method candidate = null;
        int count = 0;
        for (Method m : listenerCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) || m.isSynthetic() || m.isBridge()) continue;
            if (m.getReturnType() != void.class) continue;
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1 && StatusBarNotification.class.isAssignableFrom(params[0])) {
                String name = m.getName();
                if (!name.startsWith("onNotification") && !name.startsWith("access$")) {
                    candidate = m;
                    count++;
                }
            }
        }
        if (count == 1 && candidate != null) {
            candidate.setAccessible(true);
            return candidate;
        }
        for (Method m : listenerCls.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || m.getReturnType() != void.class) continue;
            if (!"access$handleNotificationPosted".equals(m.getName())) continue;
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 2
                    && params[0].isAssignableFrom(listenerCls)
                    && StatusBarNotification.class.isAssignableFrom(params[1])) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Method findNotificationListenerCallbackMethod(Class<?> listenerCls, String methodName) {
        if (listenerCls == null) return null;
        Method fallbackMultiArg = null;
        for (Method m : listenerCls.getDeclaredMethods()) {
            if (!methodName.equals(m.getName()) || m.isBridge() || m.isSynthetic()) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1
                    && StatusBarNotification.class.isAssignableFrom(params[0])) {
                m.setAccessible(true);
                return m;
            }
            if (params.length >= 2
                    && StatusBarNotification.class.isAssignableFrom(params[0])) {
                m.setAccessible(true);
                fallbackMultiArg = m;
            }
        }
        return fallbackMultiArg;
    }

    static Method findLockOrScreenOffCheckMethod(Class<?> listenerCls) {
        if (listenerCls == null) return null;
        try {
            Method exact = listenerCls.getDeclaredMethod("q");
            if (exact.getReturnType() == boolean.class && !Modifier.isStatic(exact.getModifiers())) {
                exact.setAccessible(true);
                return exact;
            }
        } catch (NoSuchMethodException ignored) {
        }
        Method candidate = null;
        int count = 0;
        for (Method m : listenerCls.getDeclaredMethods()) {
            if (m.isSynthetic() || Modifier.isStatic(m.getModifiers())) continue;
            if (m.getParameterTypes().length == 0 && m.getReturnType() == boolean.class) {
                String name = m.getName();
                if (!name.startsWith("on") && !name.startsWith("access$")) {
                    candidate = m;
                    count++;
                }
            }
        }
        if (count == 1 && candidate != null) {
            candidate.setAccessible(true);
            return candidate;
        }
        return null;
    }

    static Method findPrimarySendMessageMethod(Class<?> deviceServiceCls) {
        for (Method m : findSendMessageMethods(deviceServiceCls)) {
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 5
                    && params[0] == String.class
                    && List.class.isAssignableFrom(params[1])
                    && params[2] == String.class
                    && params[3] == int.class) {
                return m;
            }
        }
        return null;
    }

    static Method findNotifClickPendingIntentMethod(ClassLoader cl) {
        if (cl == null) return null;
        Class<?> cls = ObfuscatedClassResolver.resolveClass(
                cl,
                BridgeProtocol.VOICEASSIST_PACKAGE,
                "notif_click_rpc",
                new String[]{"em.b"},
                name -> ObfuscatedClassResolver.isShortObfuscatedClassName(name)
                        || name.startsWith("com.aios.osbot."),
                classCandidate -> findPendingIntentMethodOnClass(classCandidate) != null
        );
        return cls != null ? findPendingIntentMethodOnClass(cls) : null;
    }

    private static Method findPendingIntentMethodOnClass(Class<?> cls) {
        if (cls == null) return null;
        try {
            boolean hasNotifClickHandler = false;
            for (Method other : cls.getDeclaredMethods()) {
                if ("handle".equals(other.getName())) {
                    hasNotifClickHandler = true;
                    break;
                }
            }
            if (!hasNotifClickHandler) {
                return null;
            }
            for (Method m : cls.getDeclaredMethods()) {
                if (m.isBridge() || m.isSynthetic()) continue;
                Class<?>[] params = m.getParameterTypes();
                if (params.length == 1
                        && params[0] == String.class
                        && PendingIntent.class.isAssignableFrom(m.getReturnType())) {
                    m.setAccessible(true);
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static List<Method> findSendMessageMethods(Class<?> deviceServiceCls) {
        List<Method> result = new ArrayList<>();
        if (deviceServiceCls == null) return result;
        for (Method m : deviceServiceCls.getDeclaredMethods()) {
            if (m.isBridge() || m.isSynthetic()) continue;
            String name = m.getName();
            if (!"sendMessage".equals(name) && !name.startsWith("sendMessage-")) continue;
            Class<?>[] params = m.getParameterTypes();
            if (params.length < 3) continue;
            boolean hasStringParam = false;
            for (Class<?> p : params) {
                if (p == String.class) {
                    hasStringParam = true;
                    break;
                }
            }
            if (hasStringParam) {
                m.setAccessible(true);
                result.add(m);
            }
        }
        return result;
    }

    static int findNotifForwardDeviceExtraIndex(Object[] args) {
        if (args == null) return -1;
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (arg instanceof String) {
                String s = (String) arg;
                if (s.contains("\"notif.forward\"") && !s.contains("\"mmfAction\":\"remove\"")) {
                    return i;
                }
            }
        }
        return -1;
    }

    static List<Method> findRpcHandleMethods(Class<?> rpcCls) {
        List<Method> result = new ArrayList<>();
        if (rpcCls == null) return result;
        for (Method m : rpcCls.getDeclaredMethods()) {
            if (!"handle".equals(m.getName()) || m.isBridge() || m.isSynthetic()) continue;
            Class<?>[] params = m.getParameterTypes();
            if (params.length >= 2 && params[0] == String.class
                    && params[1] != String.class && !params[1].isPrimitive()) {
                m.setAccessible(true);
                result.add(m);
            }
        }
        return result;
    }

    static String resolveTargetDeviceIdFromArgs(Object[] args, int extraIdx) {
        if (args == null) return "";
        for (int i = 0; i < Math.min(args.length, extraIdx); i++) {
            if (args[i] instanceof String) {
                String s = ((String) args[i]).trim();
                if (!s.isEmpty()) return s;
            }
        }
        if (args.length > 1 && args[1] instanceof List) {
            for (Object item : (List<?>) args[1]) {
                if (item instanceof String && !((String) item).trim().isEmpty()) {
                    return ((String) item).trim();
                }
            }
        }
        return "";
    }

    static Object unwrapDaggerDoubleCheck(Object candidate) {
        if (candidate == null) return null;
        String cn = candidate.getClass().getName();
        if (VoiceAssistBridgeHandler.CLS_SUB_STORE.equals(cn)
                || VoiceAssistBridgeHandler.CLS_PERM_STORE.equals(cn)
                || VoiceAssistBridgeHandler.CLS_MANAGE_TOOL.equals(cn)) {
            return candidate;
        }
        // Dagger DoubleCheck 类通常有两个字段: provider + instance(Object)
        for (java.lang.reflect.Field inner : candidate.getClass().getDeclaredFields()) {
            if (inner.getType() == Object.class) {
                try {
                    inner.setAccessible(true);
                    Object inst = inner.get(candidate);
                    if (inst != null && !inst.getClass().getName().contains("UNINITIALIZED")) {
                        return inst;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return candidate;
    }

    static JSONObject serializeRule(Object rule, boolean paused) throws Exception {
        JSONObject obj = new JSONObject();
        String ruleId = callString(rule, "getRuleId");
        obj.put("ruleId", ruleId);
        obj.put("status", callString(rule, "getStatus"));
        obj.put("paused", paused);
        Object src = callObj(rule, "getSource");
        if (src != null) {
            JSONObject s = new JSONObject();
            s.put("deviceId", callString(src, "getDeviceId"));
            s.put("deviceName", callString(src, "getDeviceName"));
            obj.put("source", s);
        }
        Object dst = callObj(rule, "getTarget");
        if (dst != null) {
            JSONObject t = new JSONObject();
            t.put("deviceId", callString(dst, "getDeviceId"));
            t.put("deviceName", callString(dst, "getDeviceName"));
            obj.put("target", t);
        }
        Object filter = callObj(rule, "getFilter");
        if (filter != null) {
            JSONObject fj = new JSONObject();
            fj.put("ruleText", callString(filter, "getRuleText"));
            JSONArray groupsArr = new JSONArray();
            Object groups = callObj(filter, "getAndGroups");
            if (groups instanceof List) {
                for (Object g : (List<?>) groups) {
                    if (g == null) continue;
                    JSONObject gj = new JSONObject();
                    JSONArray branchesArr = new JSONArray();
                    Object branches = callObj(g, "getBranches");
                    if (branches instanceof List) {
                        for (Object branch : (List<?>) branches) {
                            if (!(branch instanceof List)) continue;
                            JSONArray condsArr = new JSONArray();
                            for (Object c : (List<?>) branch) {
                                if (c == null) continue;
                                JSONObject cj = new JSONObject();
                                cj.put("field", callString(c, "getField"));
                                cj.put("op", callString(c, "getOp"));
                                cj.put("value", callString(c, "getValue"));
                                condsArr.put(cj);
                            }
                            branchesArr.put(condsArr);
                        }
                    }
                    gj.put("branches", branchesArr);
                    groupsArr.put(gj);
                }
            }
            fj.put("andGroups", groupsArr);
            obj.put("filter", fj);
        }
        return obj;
    }

    /**
     * 对齐超级小爱原生 ManageNotificationTool#localDeviceDisplayName 的命名格式：
     * 优先通过 ManageNotificationTool / DeviceService 获取账号维度本机名并与 Build.DEVICE 用 "/" 拼接
     * （例如 "柠小芒的 Xiaomi 14/houji"），未就绪时回退至系统设备名与 Build.DEVICE。
     */
    static String resolveLocalDeviceName(
            Context context,
            String localDeviceId,
            Object manageTool,
            Object deviceService
    ) {
        if (context == null) {
            return Build.DEVICE != null && !Build.DEVICE.isEmpty() ? Build.DEVICE : Build.MODEL;
        }
        ClassLoader cl = context.getClassLoader();

        // 1. 若 ManageNotificationTool 已实例化，直接调用原生 localDeviceDisplayName
        if (manageTool != null && localDeviceId != null && !localDeviceId.isEmpty()) {
            try {
                Method m = findMethodByName(manageTool.getClass(), "localDeviceDisplayName", 2);
                if (m != null) {
                    Object res = invokeSuspend(cl, manageTool, m, localDeviceId);
                    if (res instanceof String && !((String) res).trim().isEmpty()
                            && !"本机".equals(((String) res).trim())) {
                        String trimmed = ((String) res).trim();
                        sCachedNativeDeviceName = trimmed;
                        return trimmed;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // 2. 通过 DeviceService (fm.b) 查询 getDeviceInfo 或 getDeviceList 中的本机记录
        String accountDevName = "";
        if (deviceService != null) {
            if (localDeviceId != null && !localDeviceId.isEmpty()) {
                try {
                    Method getDevInfo = findMethodByName(deviceService.getClass(), "getDeviceInfo", 2);
                    if (getDevInfo != null) {
                        Object devInfo = invokeSuspend(cl, deviceService, getDevInfo, localDeviceId);
                        if (devInfo != null) {
                            String name = callString(devInfo, "getName");
                            if (!name.trim().isEmpty()) {
                                accountDevName = name.trim();
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (accountDevName.isEmpty()) {
                try {
                    Method getDevList = findMethodByName(deviceService.getClass(), "getDeviceList", 1);
                    if (getDevList != null) {
                        Object listObj = invokeSuspend(cl, deviceService, getDevList);
                        if (listObj instanceof List) {
                            for (Object dev : (List<?>) listObj) {
                                if (dev != null && callBool(dev, "isCurrentDevice")) {
                                    String name = callString(dev, "getName");
                                    if (!name.trim().isEmpty()) {
                                        accountDevName = name.trim();
                                    }
                                    break;
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        if (!accountDevName.isEmpty()) {
            String formatted = formatNativeDeviceDisplayName(accountDevName);
            sCachedNativeDeviceName = formatted;
            return formatted;
        }
        if (!sCachedNativeDeviceName.isEmpty()) {
            return sCachedNativeDeviceName;
        }

        // 3. 通道尚未初始化时的系统设置回退（依旧保持 "<名称>/<Build.DEVICE>" 格式）
        String fallbackName = "";
        try {
            String bt = Settings.Secure.getString(context.getContentResolver(), "bluetooth_name");
            if (bt != null && !bt.trim().isEmpty()) fallbackName = bt.trim();
        } catch (Throwable ignored) {
        }
        if (fallbackName.isEmpty()) {
            try {
                String market = Settings.Global.getString(context.getContentResolver(), "device_name");
                if (market != null && !market.trim().isEmpty()) fallbackName = market.trim();
            } catch (Throwable ignored) {
            }
        }
        if (fallbackName.isEmpty()) {
            fallbackName = Build.MODEL != null ? Build.MODEL.trim() : "";
        }
        String formatted = formatNativeDeviceDisplayName(fallbackName);
        return formatted.isEmpty() ? "本机" : formatted;
    }

    private static String formatNativeDeviceDisplayName(String baseName) {
        String p1 = baseName != null ? baseName.trim() : "";
        String p2 = Build.DEVICE != null ? Build.DEVICE.trim() : "";
        if (!p1.isEmpty() && !p2.isEmpty() && !p1.equals(p2) && !p1.endsWith("/" + p2)) {
            return p1 + "/" + p2;
        }
        return !p1.isEmpty() ? p1 : p2;
    }

    static Object invokeSuspend(ClassLoader cl, Object target, Method method, Object... leadingArgs) throws Exception {
        Class<?> contCls = cl.loadClass("kotlin.coroutines.Continuation");
        Class<?> emptyCtxCls = cl.loadClass("kotlin.coroutines.EmptyCoroutineContext");
        final Object emptyCtx = emptyCtxCls.getField("INSTANCE").get(null);

        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<Object> resultRef = new AtomicReference<>();

        Object continuation = Proxy.newProxyInstance(cl, new Class<?>[]{contCls}, (proxy, m, args) -> {
            String name = m.getName();
            if ("getContext".equals(name)) {
                return emptyCtx;
            } else if ("resumeWith".equals(name) && args != null && args.length == 1) {
                resultRef.set(args[0]);
                latch.countDown();
                return null;
            }
            return null;
        });

        Object[] fullArgs = new Object[leadingArgs.length + 1];
        System.arraycopy(leadingArgs, 0, fullArgs, 0, leadingArgs.length);
        fullArgs[leadingArgs.length] = continuation;

        Object syncOrSuspended = method.invoke(target, fullArgs);
        boolean isSuspended = syncOrSuspended != null && "COROUTINE_SUSPENDED".equals(syncOrSuspended.toString());
        Object result;
        if (!isSuspended) {
            result = syncOrSuspended;
        } else {
            boolean done = latch.await(6, TimeUnit.SECONDS);
            if (!done) {
                throw new IllegalStateException(method.getName() + " timed out");
            }
            result = resultRef.get();
        }
        if (result != null && result.getClass().getName().endsWith("Failure")) {
            throw new IllegalStateException(method.getName() + " failed: " + result);
        }
        return result;
    }

    static File findJsonFile(Context context, String fileName) {
        if (context == null) return null;
        File[] candidates = new File[]{
                new File(context.getFilesDir(), fileName),
                new File(context.getFilesDir(), "osbot/" + fileName)
        };
        for (File f : candidates) {
            if (f.exists()) return f;
        }
        return candidates[0];
    }

    static String readFileUtf8(File file) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    static boolean hasMethod(Class<?> cls, String name) {
        for (Method m : cls.getMethods()) {
            if (name.equals(m.getName())) return true;
        }
        return false;
    }

    static Method findMethodByName(Class<?> cls, String name, int paramCount) {
        for (Method m : cls.getMethods()) {
            if (name.equals(m.getName()) && m.getParameterTypes().length == paramCount) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    static Object callObj(Object target, String method) {
        try {
            Method m = target.getClass().getMethod(method);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static String callString(Object target, String method) {
        Object v = callObj(target, method);
        return v != null ? v.toString() : "";
    }

    static boolean callBool(Object target, String method) {
        Object v = callObj(target, method);
        return Boolean.TRUE.equals(v);
    }

    static String extractPkgFromAndroidNotifKey(String notifKey) {
        if (notifKey == null || notifKey.isEmpty()) return "";
        // Android StatusBarNotification key 标准格式: userId|pkg|id|tag|uid
        int first = notifKey.indexOf('|');
        if (first < 0) return "";
        int second = notifKey.indexOf('|', first + 1);
        if (second <= first + 1) return "";
        return notifKey.substring(first + 1, second).trim();
    }

    static String charSequenceToString(CharSequence cs) {
        return cs != null ? cs.toString() : "";
    }

    static String safeStr(String s) {
        return s != null ? s : "";
    }
}
