package com.xiaomi.mirror.fix.bridge;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.ContentProvider;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import com.xiaomi.mirror.fix.hook.ObfuscatedClassResolver;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 运行在 com.miui.voiceassist (超级小爱) 进程内的桥接服务端：
 * 捕获 NotificationSubscriptionStore / NotificationForwardPermissionStore / DeviceService /
 * ManageNotificationTool / NotificationForwardListener 实例，并提供可视化读/写与权限激活能力。
 */
public final class VoiceAssistBridgeHandler {

    public static final String CLS_SUB_STORE = "com.aios.osbot.tools.notification.NotificationSubscriptionStore";
    public static final String CLS_PERM_STORE = "com.aios.osbot.tools.notification.NotificationForwardPermissionStore";
    public static final String CLS_MANAGE_TOOL = "com.aios.osbot.tools.notification.ManageNotificationTool";
    public static final String CLS_LISTENER = "com.aios.osbot.im.service.notification.NotificationForwardListener";
    public static final String CLS_DEVICE_SERVICE_IMPL = "fm.b";
    public static final String[] CANDIDATE_DEVICE_SERVICE_IMPLS = new String[]{"fm.b", "rm.b"};
    public static final String CLS_NOTIF_FORWARD_RPC = "com.aios.osbot.interconnect.rpc.a";

    public interface DeviceServiceHookRegistrar {
        void hookDeviceServiceClass(Class<?> deviceServiceCls);
    }

    private static volatile Object sSubscriptionStore;
    private static volatile Object sPermissionStore;
    private static volatile Object sDeviceService;
    private static volatile Object sManageTool;
    private static volatile Object sForwardListener;
    private static volatile Context sAppContext;
    private static volatile DeviceServiceHookRegistrar sDeviceServiceHookRegistrar;
    private static final Set<String> sHookedDeviceServiceClasses = Collections.synchronizedSet(new HashSet<>());

    private static final String PREFS_VA_MODULE = "mmf_voiceassist_module_prefs";
    private static final String KEY_PAUSED_RULE_IDS = "paused_rule_ids_json";
    private static final String KEY_BLOCKED_INCOMING_PKGS = "blocked_incoming_pkgs_json";
    private static final String KEY_RECENT_INCOMING_APPS = "recent_incoming_apps_json";
    private static final int MAX_RECENT_INCOMING_APPS = 30;
    private static final int MAX_LOCAL_LABEL_CACHE = 128;
    private static final long INCOMING_PEER_TTL_MS = 30_000L;
    private static final NotifyHistoryStore sHistoryStore = new NotifyHistoryStore("mmf_va_history_v1.json", 300);

    private static volatile String sCachedNativeDeviceName = "";
    private static final Object sPrefsLock = new Object();
    private static volatile boolean sPrefsLoaded = false;
    private static final Set<String> sPausedRuleIds = new LinkedHashSet<>();
    private static final Set<String> sBlockedIncomingPackages = new LinkedHashSet<>();
    private static final Map<String, RecentIncomingApp> sRecentIncomingApps = new LinkedHashMap<>();
    private static final Map<String, String> sLocalAppLabelCache = new LinkedHashMap<>(32, 0.75f, true);
    private static final long DEVICE_CACHE_TTL_MS = 30_000L;
    private static volatile long sDeviceCacheWarmedAtMs = 0L;
    private static final ExecutorService sBgWarmExecutor = Executors.newSingleThreadExecutor();
    private static final Map<String, String> sDeviceNameCache = new LinkedHashMap<>();
    private static final Map<String, String> sDeviceTransportCache = new LinkedHashMap<>();
    private static final Map<String, RecentIncomingPeer> sRecentIncomingPeers = new LinkedHashMap<>(32, 0.75f, true);
    private static final ExecutorService sBgSendExecutor = Executors.newSingleThreadExecutor();
    private static final ThreadLocal<Boolean> sCurrentOutgoingIsFocus = new ThreadLocal<>();
    private static final long SENT_FOCUS_TTL_MS = 24 * 60 * 60_000L;
    private static final long INTENT_CACHE_TTL_MS = 10 * 60_000L;
    private static final int MAX_SENT_FOCUS_RECORDS = 64;
    private static final Map<String, SentFocusRecord> sSentFocusRecords = new LinkedHashMap<>(32, 0.75f, true);
    private static final Map<String, CachedOutgoingIntent> sOutgoingIntentByKey = new LinkedHashMap<>(32, 0.75f, true);
    private static final Map<String, CachedOutgoingIntent> sOutgoingIntentByPkg = new LinkedHashMap<>(32, 0.75f, true);

    private static final class SentTargetChannel {
        final String deviceId;
        final int channel;

        SentTargetChannel(String deviceId, int channel) {
            this.deviceId = deviceId != null ? deviceId : "";
            this.channel = channel;
        }
    }

    private static final class SentFocusRecord {
        final String notifKey;
        final String pkg;
        final String srcTag;
        final int srcId;
        final String sourceDeviceId;
        final String sourceDeviceName;
        final long updatedAtMs;
        final List<SentTargetChannel> targets = new ArrayList<>();

        SentFocusRecord(
                String notifKey,
                String pkg,
                String srcTag,
                int srcId,
                String sourceDeviceId,
                String sourceDeviceName,
                long updatedAtMs
        ) {
            this.notifKey = notifKey;
            this.pkg = pkg;
            this.srcTag = srcTag;
            this.srcId = srcId;
            this.sourceDeviceId = sourceDeviceId;
            this.sourceDeviceName = sourceDeviceName;
            this.updatedAtMs = updatedAtMs;
        }

        void addTarget(String deviceId, int channel) {
            if (deviceId == null || deviceId.isEmpty()) return;
            for (SentTargetChannel tc : targets) {
                if (deviceId.equals(tc.deviceId)) return;
            }
            targets.add(new SentTargetChannel(deviceId, channel));
        }
    }

    private static final class CachedOutgoingIntent {
        final String notifKey;
        final String pkg;
        final PendingIntent contentIntent;
        final long updatedAtMs;

        CachedOutgoingIntent(String notifKey, String pkg, PendingIntent contentIntent, long updatedAtMs) {
            this.notifKey = notifKey != null ? notifKey : "";
            this.pkg = pkg != null ? pkg : "";
            this.contentIntent = contentIntent;
            this.updatedAtMs = updatedAtMs;
        }
    }

    private static final class RecentIncomingPeer {
        final String peerId;
        final String appName;
        final String renderHint;
        final long seenAtMs;

        RecentIncomingPeer(String peerId, String appName, String renderHint, long seenAtMs) {
            this.peerId = peerId != null ? peerId : "";
            this.appName = appName != null ? appName : "";
            this.renderHint = renderHint != null ? renderHint : "";
            this.seenAtMs = seenAtMs;
        }
    }

    private static final class RecentIncomingApp {
        final String packageName;
        final String appName;
        final long lastSeenMs;

        RecentIncomingApp(String packageName, String appName, long lastSeenMs) {
            this.packageName = packageName;
            this.appName = appName;
            this.lastSeenMs = lastSeenMs;
        }
    }

    private VoiceAssistBridgeHandler() {
    }

    public static void captureAppContext(Context context) {
        if (context != null && sAppContext == null) {
            sAppContext = context.getApplicationContext();
        }
        ObfuscatedClassResolver.attachContext(sAppContext);
        ensurePrefsLoaded(sAppContext);
        sHistoryStore.ensureLoaded(sAppContext);
    }

    private static Context resolveBestContext() {
        Context ctx = sAppContext;
        if (ctx != null) return ctx;
        try {
            Class<?> atCls = Class.forName("android.app.ActivityThread");
            Method currentApp = atCls.getMethod("currentApplication");
            Object app = currentApp.invoke(null);
            if (app instanceof Context) {
                sAppContext = ((Context) app).getApplicationContext();
                return sAppContext;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void ensurePrefsLoaded(Context hintContext) {
        if (sPrefsLoaded) return;
        synchronized (sPrefsLock) {
            if (sPrefsLoaded) return;
            Context ctx = hintContext != null ? hintContext.getApplicationContext() : resolveBestContext();
            if (ctx == null) return;
            if (sAppContext == null) {
                sAppContext = ctx;
            }
            try {
                SharedPreferences prefs = ctx.getSharedPreferences(PREFS_VA_MODULE, Context.MODE_PRIVATE);
                readJsonStringSet(prefs.getString(KEY_PAUSED_RULE_IDS, "[]"), sPausedRuleIds);
                readJsonStringSet(prefs.getString(KEY_BLOCKED_INCOMING_PKGS, "[]"), sBlockedIncomingPackages);
                readRecentIncomingAppsJson(prefs.getString(KEY_RECENT_INCOMING_APPS, "[]"));
            } catch (Throwable ignored) {
            }
            sPrefsLoaded = true;
        }
    }

    private static void readJsonStringSet(String raw, Set<String> target) {
        target.clear();
        if (raw == null || raw.trim().isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String item = arr.optString(i, "").trim();
                if (!item.isEmpty()) target.add(item);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void readRecentIncomingAppsJson(String raw) {
        sRecentIncomingApps.clear();
        if (raw == null || raw.trim().isEmpty()) return;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String pkg = obj.optString("packageName", "").trim();
                if (pkg.isEmpty()) continue;
                String appName = obj.optString("appName", "").trim();
                long lastSeenMs = obj.optLong("lastSeenMs", 0L);
                sRecentIncomingApps.put(pkg, new RecentIncomingApp(pkg, appName, lastSeenMs));
            }
        } catch (Throwable ignored) {
        }
    }

    private static void persistStringSetLocked(String prefKey, Set<String> values) {
        Context ctx = resolveBestContext();
        if (ctx == null) return;
        try {
            JSONArray arr = new JSONArray();
            for (String v : values) {
                if (v != null && !v.trim().isEmpty()) {
                    arr.put(v.trim());
                }
            }
            ctx.getSharedPreferences(PREFS_VA_MODULE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(prefKey, arr.toString())
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    private static void persistRecentIncomingAppsLocked() {
        Context ctx = resolveBestContext();
        if (ctx == null) return;
        try {
            JSONArray arr = recentIncomingAppsToJsonLocked();
            ctx.getSharedPreferences(PREFS_VA_MODULE, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_RECENT_INCOMING_APPS, arr.toString())
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    private static JSONArray recentIncomingAppsToJsonLocked() {
        List<RecentIncomingApp> sorted = new ArrayList<>(sRecentIncomingApps.values());
        sorted.sort((a, b) -> Long.compare(b.lastSeenMs, a.lastSeenMs));
        JSONArray arr = new JSONArray();
        for (RecentIncomingApp item : sorted) {
            JSONObject obj = new JSONObject();
            try {
                obj.put("packageName", item.packageName);
                obj.put("appName", item.appName);
                obj.put("lastSeenMs", item.lastSeenMs);
                arr.put(obj);
            } catch (Throwable ignored) {
            }
        }
        return arr;
    }

    public static Method findGetActiveRulesMethod(Class<?> subStoreCls) {
        if (subStoreCls == null) return null;
        try {
            Method m = subStoreCls.getDeclaredMethod("getActiveRules", String.class);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isRulePaused(String ruleId) {
        if (ruleId == null || ruleId.trim().isEmpty()) return false;
        ensurePrefsLoaded(null);
        synchronized (sPrefsLock) {
            return sPausedRuleIds.contains(ruleId.trim());
        }
    }

    public static Object filterActiveRulesForHook(Object activeRulesResult) {
        if (!(activeRulesResult instanceof List)) {
            return activeRulesResult;
        }
        ensurePrefsLoaded(null);
        List<?> list = (List<?>) activeRulesResult;
        if (list.isEmpty()) return activeRulesResult;
        synchronized (sPrefsLock) {
            if (sPausedRuleIds.isEmpty()) {
                return activeRulesResult;
            }
        }
        List<Object> filtered = new ArrayList<>(list.size());
        for (Object rule : list) {
            if (rule == null) continue;
            String ruleId = callString(rule, "getRuleId");
            if (!isRulePaused(ruleId)) {
                filtered.add(rule);
            }
        }
        return filtered;
    }

    private static void recordRecentIncomingApp(String pkg, String appName) {
        if (pkg == null) return;
        String cleanPkg = pkg.trim();
        if (cleanPkg.isEmpty() || BridgeProtocol.VOICEASSIST_PACKAGE.equals(cleanPkg)) return;
        ensurePrefsLoaded(null);
        String cleanName = appName != null ? appName.trim() : "";
        long now = System.currentTimeMillis();
        synchronized (sPrefsLock) {
            RecentIncomingApp existing = sRecentIncomingApps.get(cleanPkg);
            String finalName = !cleanName.isEmpty() ? cleanName : (existing != null ? existing.appName : "");
            boolean unchangedRecent = existing != null
                    && finalName.equals(existing.appName)
                    && (now - existing.lastSeenMs) < 30_000L;
            if (unchangedRecent) return;
            sRecentIncomingApps.put(cleanPkg, new RecentIncomingApp(cleanPkg, finalName, now));
            if (sRecentIncomingApps.size() > MAX_RECENT_INCOMING_APPS) {
                List<RecentIncomingApp> sorted = new ArrayList<>(sRecentIncomingApps.values());
                sorted.sort((a, b) -> Long.compare(b.lastSeenMs, a.lastSeenMs));
                sRecentIncomingApps.clear();
                for (int i = 0; i < Math.min(MAX_RECENT_INCOMING_APPS, sorted.size()); i++) {
                    RecentIncomingApp item = sorted.get(i);
                    sRecentIncomingApps.put(item.packageName, item);
                }
            }
            persistRecentIncomingAppsLocked();
        }
    }

    private static String resolveLocalPackageLabel(String pkg) {
        if (pkg == null) return "";
        String cleanPkg = pkg.trim();
        if (cleanPkg.isEmpty()) return "";
        synchronized (sLocalAppLabelCache) {
            String cached = sLocalAppLabelCache.get(cleanPkg);
            if (cached != null) return cached;
        }
        Context ctx = resolveBestContext();
        if (ctx == null) return "";
        String label = "";
        try {
            PackageManager pm = ctx.getPackageManager();
            if (pm != null) {
                ApplicationInfo ai = pm.getApplicationInfo(cleanPkg, 0);
                CharSequence cs = pm.getApplicationLabel(ai);
                if (cs != null) {
                    String s = cs.toString().trim();
                    if (!s.isEmpty() && !cleanPkg.equals(s)) {
                        label = s;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        synchronized (sLocalAppLabelCache) {
            if (sLocalAppLabelCache.size() >= MAX_LOCAL_LABEL_CACHE) {
                Iterator<String> it = sLocalAppLabelCache.keySet().iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            sLocalAppLabelCache.put(cleanPkg, label);
        }
        return label;
    }

    /**
     * 发送端 Intercept：为 notif.forward 注入超级岛参数（如开启）及来源应用显示名，供接收端友好展示拒收清单。
     */
    public static String enrichOutgoingNotifForward(String deviceExtra) {
        if (deviceExtra == null || !deviceExtra.contains("\"notif.forward\"")) {
            return null;
        }
        String focusUpdated = FocusIslandSyncHelper.injectOutgoingFocusIfPresent(deviceExtra);
        String candidate = focusUpdated != null ? focusUpdated : deviceExtra;
        try {
            JSONObject root = new JSONObject(candidate);
            JSONObject envelope = root.optJSONObject("envelope");
            if (envelope == null) return focusUpdated;
            JSONObject params = envelope.optJSONObject("params");
            if (params == null || !"notif.forward".equals(params.optString("rpccallMethod"))) {
                return focusUpdated;
            }
            JSONObject rpcParams = params.optJSONObject("rpccallParams");
            if (rpcParams == null) return focusUpdated;
            JSONObject notifJson = rpcParams.optJSONObject("notification");
            if (notifJson == null) return focusUpdated;

            String pkg = notifJson.optString("packageName", "").trim();
            if (!pkg.isEmpty()
                    && notifJson.optString("mmfAppName", "").isEmpty()
                    && notifJson.optString("appName", "").isEmpty()) {
                String label = resolveLocalPackageLabel(pkg);
                if (!label.isEmpty()) {
                    notifJson.put("mmfAppName", label);
                    return root.toString();
                }
            }
            return focusUpdated;
        } catch (Throwable ignored) {
            return focusUpdated;
        }
    }

    public static boolean onIncomingRpcAndCheckBlocked(Object rpcCall) {
        return onIncomingRpcAndCheckBlocked("", rpcCall);
    }

    public static boolean onIncomingRpcAndCheckBlocked(String fromDeviceId, Object rpcCall) {
        if (rpcCall == null) return false;
        try {
            Object methodObj = rpcCall.getClass().getMethod("getRpccallMethod").invoke(rpcCall);
            if (!"notif.forward".equals(methodObj)) return false;
            Object paramsObj = rpcCall.getClass().getMethod("getRpccallParams").invoke(rpcCall);
            if (!(paramsObj instanceof JSONObject)) return false;
            JSONObject notifJson = ((JSONObject) paramsObj).optJSONObject("notification");
            if (notifJson == null) return false;

            String pkg = notifJson.optString("packageName", "").trim();
            if (pkg.isEmpty()) return false;
            String peerId = fromDeviceId != null ? fromDeviceId.trim() : "";
            if ("remove".equals(notifJson.optString("mmfAction", ""))) {
                String sourceDev = ((JSONObject) paramsObj).optString("sourceDeviceId", peerId).trim();
                String srcTag = notifJson.optString("notificationTag", "");
                int srcId = notifJson.optInt("notificationId", 0);
                Context ctx = resolveBestContext();
                FocusIslandSyncHelper.cancelIncomingFocusBySlot(ctx, sourceDev, pkg, srcTag, srcId);
                String expectedTag = FocusIslandSyncHelper.computeVoiceAssistForwardTag(sourceDev, pkg, srcTag);
                sHistoryStore.markSlotWithdrawn(
                        ctx, NotifyHistoryStore.CHANNEL_VA, pkg, expectedTag, " · 已随手机端关闭自动撤回"
                );
                return true;
            }
            String appName = notifJson.optString("mmfAppName", "").trim();
            if (appName.isEmpty()) {
                appName = notifJson.optString("appName", "").trim();
            }
            String title = notifJson.optString("title", "");
            String content = notifJson.optString("content", "");
            String verifyCode = notifJson.optString("verifyCode", "");
            String renderHint = !verifyCode.isEmpty()
                    ? "验证码"
                    : (notifJson.has("mmfFocus") ? "超级岛样式" : "");

            recordRecentIncomingApp(pkg, appName);
            cacheIncomingPeer(peerId, pkg, appName, title, content, renderHint);

            ensurePrefsLoaded(null);
            boolean blocked;
            synchronized (sPrefsLock) {
                blocked = sBlockedIncomingPackages.contains(pkg);
            }
            if (blocked) {
                Context ctx = resolveBestContext();
                String finalAppName = !appName.isEmpty() ? appName : resolveLocalPackageLabel(pkg);
                sHistoryStore.recordCoalesced(
                        ctx,
                        NotifyHistoryStore.CHANNEL_VA,
                        NotifyHistoryStore.DIR_INCOMING,
                        pkg,
                        finalAppName,
                        peerId,
                        lookupDeviceNameCached(peerId),
                        title,
                        content,
                        lookupDeviceTransportCached(peerId),
                        NotifyHistoryStore.STATUS_BLOCKED,
                        "已拦截：该应用在拒收名单中",
                        renderHint,
                        "",
                        0L,
                        "stage=incoming_rpc; blockedBy=incoming_list; hasFocus=" + (notifJson.has("mmfFocus") ? 1 : 0)
                );
            }
            return blocked;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isIncomingNotificationBlocked(String tag, Notification notification) {
        if (notification == null || notification.extras == null) return false;
        Bundle extras = notification.extras;
        boolean isNfTag = tag != null && (tag.startsWith("nf:") || tag.startsWith("nf_summary:"));
        String pkg = extras.getString("hyperOs.packageName", "");
        if (pkg == null) pkg = "";
        pkg = pkg.trim();
        if (!isNfTag && !(tag == null && !pkg.isEmpty())) {
            return false;
        }
        if (pkg.isEmpty()) {
            return false;
        }
        String appName = extras.getString("hyperOs.appName", "");
        recordRecentIncomingApp(pkg, appName);
        ensurePrefsLoaded(null);
        boolean blocked;
        synchronized (sPrefsLock) {
            blocked = sBlockedIncomingPackages.contains(pkg);
        }
        if (blocked && (tag == null || !tag.startsWith("nf_summary:"))) {
            String title = charSequenceToString(extras.getCharSequence("android.title"));
            String content = charSequenceToString(extras.getCharSequence("android.text"));
            RecentIncomingPeer peer = findIncomingPeer(pkg, title, content);
            String peerId = peer != null ? peer.peerId : "";
            String finalAppName = !appName.trim().isEmpty()
                    ? appName.trim()
                    : (peer != null && !peer.appName.isEmpty() ? peer.appName : resolveLocalPackageLabel(pkg));
            sHistoryStore.recordCoalesced(
                    resolveBestContext(),
                    NotifyHistoryStore.CHANNEL_VA,
                    NotifyHistoryStore.DIR_INCOMING,
                    pkg,
                    finalAppName,
                    peerId,
                    lookupDeviceNameCached(peerId),
                    title,
                    content,
                    lookupDeviceTransportCached(peerId),
                    NotifyHistoryStore.STATUS_BLOCKED,
                    "已拦截：该应用在拒收名单中",
                    "",
                    "",
                    0L,
                    "stage=incoming_notify; blockedBy=incoming_list; tag=" + (tag != null ? tag : "")
            );
        }
        return blocked;
    }

    public static void recordOutgoingNotifSend(Object[] args, int extraIdx, String deviceExtra, Throwable error) {
        if (extraIdx < 0 || deviceExtra == null) return;
        try {
            JSONObject root = new JSONObject(deviceExtra);
            JSONObject envelope = root.optJSONObject("envelope");
            if (envelope == null) return;
            JSONObject params = envelope.optJSONObject("params");
            if (params == null || !"notif.forward".equals(params.optString("rpccallMethod"))) return;
            JSONObject rpcParams = params.optJSONObject("rpccallParams");
            if (rpcParams == null) return;
            JSONObject notifJson = rpcParams.optJSONObject("notification");
            if (notifJson == null) return;

            String pkg = notifJson.optString("packageName", "").trim();
            if ("remove".equals(notifJson.optString("mmfAction", ""))) {
                return;
            }
            if (!pkg.isEmpty()) {
                synchronized (sForwardedPkgs) {
                    sForwardedPkgs.add(pkg);
                }
                clearPendingOutgoing(pkg);
            }
            if (error == null && (notifJson.has("mmfFocus") || !notifJson.optString("verifyCode", "").isEmpty())) {
                trackSentFocusRecord(args, extraIdx, rpcParams, notifJson);
            }
            String appName = notifJson.optString("mmfAppName", "").trim();
            if (appName.isEmpty()) {
                appName = notifJson.optString("appName", "").trim();
            }
            if (appName.isEmpty() && !pkg.isEmpty()) {
                appName = resolveLocalPackageLabel(pkg);
            }
            String title = notifJson.optString("title", "");
            String content = notifJson.optString("content", "");
            String verifyCode = notifJson.optString("verifyCode", "");
            String targetDeviceId = resolveTargetDeviceIdFromArgs(args, extraIdx);

            JSONObject focusObj = notifJson.optJSONObject("mmfFocus");
            String modeDesc;
            String focusKind;
            int picsCount = -1;
            if (!verifyCode.isEmpty()) {
                modeDesc = "验证码";
                focusKind = "code";
            } else if (notifJson.has("mmfFocus")) {
                boolean isFallback = focusObj != null && focusObj.optBoolean("fallback", false);
                modeDesc = isFallback ? "兼容超级岛" : "超级岛样式";
                focusKind = isFallback ? "fallback" : "native";
                JSONObject picsObj = focusObj != null ? focusObj.optJSONObject("pics") : null;
                if (picsObj != null) {
                    picsCount = picsObj.length();
                }
            } else {
                modeDesc = "普通通知";
                focusKind = "none";
            }

            String transport = lookupDeviceTransportCached(targetDeviceId);
            String status = error == null ? NotifyHistoryStore.STATUS_SENT : NotifyHistoryStore.STATUS_FAILED;
            String reason = error == null
                    ? ("已发出 · " + modeDesc)
                    : ("发送异常: " + (error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName()));

            String notifTag = notifJson.optString("notificationTag", "");
            int notifId = notifJson.optInt("notificationId", 0);
            boolean isLiveFocus = error == null && verifyCode.isEmpty() && notifJson.has("mmfFocus");
            String coalesceKey = isLiveFocus
                    ? ("focus_out:" + pkg + ":" + notifTag + ":" + notifId)
                    : "";
            long coalesceWindowMs = isLiveFocus ? NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS : 0L;

            StringBuilder dbg = new StringBuilder();
            dbg.append("focus=").append(focusKind);
            if (picsCount >= 0) {
                dbg.append("; pics=").append(picsCount);
            }
            dbg.append("; slot=").append(notifTag).append('#').append(notifId);
            dbg.append("; bypassAll=").append(FeatureConfig.isEnabled(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN) ? 1 : 0);
            dbg.append("; bypassFocus=").append(FeatureConfig.isEnabled(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS) ? 1 : 0);
            if (error != null) {
                dbg.append("; err=").append(error.getClass().getSimpleName());
                if (error.getMessage() != null) {
                    dbg.append(':').append(error.getMessage());
                }
            }

            sHistoryStore.recordCoalesced(
                    resolveBestContext(),
                    NotifyHistoryStore.CHANNEL_VA,
                    NotifyHistoryStore.DIR_OUTGOING,
                    pkg,
                    appName,
                    targetDeviceId,
                    lookupDeviceNameCached(targetDeviceId),
                    title,
                    content,
                    transport,
                    status,
                    reason,
                    modeDesc,
                    coalesceKey,
                    coalesceWindowMs,
                    dbg.toString()
            );
        } catch (Throwable ignored) {
        }
    }

    /** 已成功转发过的包名：仅对这些应用做「未进入转发流程」的兜底诊断，避免误报。 */
    private static final Set<String> sForwardedPkgs = new LinkedHashSet<>();
    private static final long PRE_SEND_TIMEOUT_MS = 10_000L;
    private static final Map<String, Long> sPendingPreSend = new LinkedHashMap<>();
    private static volatile Handler sPreSendHandler;

    private static Handler ensurePreSendHandler() {
        Handler h = sPreSendHandler;
        if (h != null) return h;
        synchronized (VoiceAssistBridgeHandler.class) {
            if (sPreSendHandler == null) {
                try {
                    sPreSendHandler = new Handler(Looper.getMainLooper());
                } catch (Throwable ignored) {
                }
            }
            return sPreSendHandler;
        }
    }

    /**
     * 记录一枚可能被转发的焦点/验证码通知；若 10 秒内仍无发送动作，则记一条「未转发」诊断。
     * 仅对曾成功转发过的应用生效，降低把「本就没有订阅该应用」误报成异常的概率。
     */
    public static void noteOutgoingCandidate(Context context, StatusBarNotification sbn) {
        try {
            if (sbn == null || sbn.getNotification() == null) return;
            Notification n = sbn.getNotification();
            Bundle extras = n.extras;
            if (extras == null) return;
            String focusParam = extras.getString("miui.focus.param");
            String verifyCode = extras.getString("verify_code");
            if ((focusParam == null || focusParam.isEmpty()) && (verifyCode == null || verifyCode.isEmpty())) {
                return;
            }
            final String pkg = sbn.getPackageName();
            if (pkg == null || pkg.isEmpty()) return;
            if (pkg.equals("android") || pkg.equals("com.android.systemui")
                    || pkg.startsWith("com.xiaomi.mirror.fix")) {
                return;
            }
            synchronized (sForwardedPkgs) {
                if (!sForwardedPkgs.contains(pkg)) return;
            }
            CharSequence titleCs = extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence contentCs = extras.getCharSequence(Notification.EXTRA_TEXT);
            final String title = titleCs != null ? titleCs.toString() : "";
            final String content = contentCs != null ? contentCs.toString() : "";
            final String key = pkg + "|" + title + "|" + content;
            Handler h = ensurePreSendHandler();
            synchronized (sPendingPreSend) {
                if (sPendingPreSend.size() > 40) {
                    Iterator<String> it = sPendingPreSend.keySet().iterator();
                    if (it.hasNext()) {
                        it.next();
                        it.remove();
                    }
                }
                sPendingPreSend.put(key, System.currentTimeMillis());
            }
            if (h == null) return;
            h.postDelayed(() -> {
                boolean pending;
                synchronized (sPendingPreSend) {
                    pending = sPendingPreSend.remove(key) != null;
                }
                if (!pending) return;
                Context ctx = context != null ? context : resolveBestContext();
                String candidateDbg = "stage=candidate_timeout; timeoutMs=" + PRE_SEND_TIMEOUT_MS
                        + "; bypassAll=" + (FeatureConfig.isEnabled(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN) ? 1 : 0)
                        + "; bypassFocus=" + (FeatureConfig.isEnabled(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS) ? 1 : 0);
                sHistoryStore.recordCoalesced(
                        ctx,
                        NotifyHistoryStore.CHANNEL_VA,
                        NotifyHistoryStore.DIR_OUTGOING,
                        pkg,
                        resolveLocalPackageLabel(pkg),
                        "",
                        "",
                        title,
                        content,
                        "",
                        NotifyHistoryStore.STATUS_SKIPPED,
                        "未转发：可能未匹配规则，或受亮屏/免打扰限制",
                        "未转发",
                        "",
                        0L,
                        candidateDbg
                );
            }, PRE_SEND_TIMEOUT_MS);
        } catch (Throwable ignored) {
        }
    }

    private static void clearPendingOutgoing(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        synchronized (sPendingPreSend) {
            Iterator<String> it = sPendingPreSend.keySet().iterator();
            while (it.hasNext()) {
                if (it.next().startsWith(pkg + "|")) {
                    it.remove();
                }
            }
        }
    }

    /**
     * 包装 sendMessage 的 Continuation，使协程异步返回的 kotlin.Result 也能被真实记录。
     * 返回 null 表示无法包装（调用方沿用同步记录）。
     */
    public static Object wrapSendContinuation(Object[] args, int extraIdx, String deviceExtra) {
        if (args == null || args.length == 0) return null;
        Object original = args[args.length - 1];
        if (original == null) return null;
        Class<?> continuationIface = null;
        try {
            for (Class<?> itf : original.getClass().getInterfaces()) {
                if (itf != null && "kotlin.coroutines.Continuation".equals(itf.getName())) {
                    continuationIface = itf;
                    break;
                }
            }
            if (continuationIface == null) {
                Class<?> loaded = Class.forName("kotlin.coroutines.Continuation", false,
                        original.getClass().getClassLoader());
                if (loaded != null && loaded.isInstance(original)) {
                    continuationIface = loaded;
                }
            }
        } catch (Throwable ignored) {
        }
        if (continuationIface == null) return null;

        final Class<?> proxyIface = continuationIface;
        final Object[] argsSnapshot = args.clone();
        final AtomicBoolean settled = new AtomicBoolean(false);
        try {
            return Proxy.newProxyInstance(proxyIface.getClassLoader(), new Class<?>[]{proxyIface},
                    (proxy, method, methodArgs) -> {
                        if (method != null && "resumeWith".equals(method.getName())) {
                            Object result = methodArgs != null && methodArgs.length > 0 ? methodArgs[0] : null;
                            if (settled.compareAndSet(false, true)) {
                                recordOutgoingNotifSend(argsSnapshot, extraIdx, deviceExtra,
                                        extractContinuationFailure(result));
                            }
                        }
                        try {
                            return method.invoke(original, methodArgs);
                        } catch (InvocationTargetException ite) {
                            throw ite.getCause() != null ? ite.getCause() : ite;
                        }
                    });
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 协程是否挂起（COROUTINE_SUSPENDED），挂起时真实结果稍后由 Continuation 回调。 */
    public static boolean isSuspendedResult(Object res) {
        if (res == null) return false;
        try {
            if (res.getClass().getName().contains("CoroutineSingletons")) return true;
            return "COROUTINE_SUSPENDED".equals(String.valueOf(res));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void recordOutgoingFromSyncResult(
            Object[] args, int extraIdx, String deviceExtra, Object res, Throwable error) {
        recordOutgoingNotifSend(args, extraIdx, deviceExtra,
                error != null ? error : extractContinuationFailure(res));
    }

    private static Throwable extractContinuationFailure(Object result) {
        if (result == null) return null;
        if (result instanceof Throwable) return (Throwable) result;

        Object current = result;
        try {
            // Continuation.resumeWith 传入装箱后的 kotlin.Result，需先拆箱再判 Result$Failure；
            // sendMessage-yxL6bBk 同步返回失败时则直接是未装箱的 kotlin.Result$Failure。
            if ("kotlin.Result".equals(current.getClass().getName())) {
                Object unboxed = null;
                boolean resolved = false;
                try {
                    Method unbox = current.getClass().getMethod("unbox-impl");
                    unboxed = unbox.invoke(current);
                    resolved = true;
                } catch (Throwable ignored) {
                }
                if (!resolved) {
                    try {
                        Field valueField = current.getClass().getDeclaredField("value");
                        valueField.setAccessible(true);
                        unboxed = valueField.get(current);
                        resolved = true;
                    } catch (Throwable ignored) {
                    }
                }
                if (!resolved || unboxed == null) return null;
                current = unboxed;
                if (current instanceof Throwable) return (Throwable) current;
            }

            if ("kotlin.Result$Failure".equals(current.getClass().getName())) {
                try {
                    Field exField = current.getClass().getDeclaredField("exception");
                    exField.setAccessible(true);
                    Object ex = exField.get(current);
                    if (ex instanceof Throwable) {
                        return (Throwable) ex;
                    }
                } catch (Throwable ignored) {
                }
                return new IllegalStateException(current.toString());
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * 统一处理接收端 NotificationManager.notify（带 tag 与不带 tag 重载共用）：
     * 返回 true 表示该通知已被拒收规则拦截，调用方应直接跳过投递。
     */
    public static boolean handleIncomingNotificationNotify(
            NotificationManager nm,
            String tag,
            int id,
            Notification notification
    ) {
        if (notification == null) return false;
        if (isIncomingNotificationBlocked(tag, notification)) {
            return true;
        }
        String renderMode = FocusIslandSyncHelper.applyIncomingFocusIfMatched(
                getAppContext(),
                nm,
                tag,
                id,
                notification
        );
        recordIncomingPosted(tag, notification, renderMode);
        return false;
    }

    public static void recordIncomingPosted(String tag, Notification notification, String renderMode) {
        if (notification == null || notification.extras == null) return;
        if (tag != null && tag.startsWith("nf_summary:")) return;
        Bundle extras = notification.extras;
        boolean isNfTag = tag != null && tag.startsWith("nf:");
        String pkg = extras.getString("hyperOs.packageName", "");
        pkg = pkg != null ? pkg.trim() : "";
        if (!isNfTag && !(tag == null && !pkg.isEmpty())) {
            return;
        }
        String appName = extras.getString("hyperOs.appName", "");
        appName = appName != null ? appName.trim() : "";
        String title = charSequenceToString(extras.getCharSequence("android.title"));
        String content = charSequenceToString(extras.getCharSequence("android.text"));
        RecentIncomingPeer peer = findIncomingPeer(pkg, title, content);
        String peerId = peer != null ? peer.peerId : "";
        if (appName.isEmpty() && peer != null && !peer.appName.isEmpty()) {
            appName = peer.appName;
        }
        if (appName.isEmpty() && !pkg.isEmpty()) {
            appName = resolveLocalPackageLabel(pkg);
        }

        String verifyCodeExtra = extras.getString("verify_code", "");
        String modeLabel;
        if ("synced_island".equals(renderMode)) {
            modeLabel = "超级岛样式";
        } else if ("fallback_island".equals(renderMode)) {
            modeLabel = "兼容超级岛";
        } else if (verifyCodeExtra != null && !verifyCodeExtra.isEmpty()) {
            modeLabel = "验证码";
        } else if ("native_island".equals(renderMode) || extras.containsKey("miui.focus.param")) {
            modeLabel = "超级岛样式";
        } else {
            modeLabel = "普通通知";
        }

        boolean isLiveFocus = ("synced_island".equals(renderMode)
                || "fallback_island".equals(renderMode)
                || ("native_island".equals(renderMode) && extras.containsKey("miui.focus.param")))
                && (verifyCodeExtra == null || verifyCodeExtra.isEmpty());
        String coalesceKey = isLiveFocus
                ? (tag != null && !tag.isEmpty() ? tag : ("focus_in:" + pkg))
                : "";
        long coalesceWindowMs = isLiveFocus ? NotifyHistoryStore.FOCUS_COALESCE_WINDOW_MS : 0L;

        String inDebug = "render=" + (renderMode != null ? renderMode : "none")
                + "; slot=" + (tag != null ? tag : "")
                + "; focusExtra=" + (extras.containsKey("miui.focus.param") ? 1 : 0)
                + "; sysuiEnh=" + (FeatureConfig.isEnabled(FeatureConfig.KEY_FOCUS_SYSTEMUI_ENHANCED) ? 1 : 0);

        sHistoryStore.recordCoalesced(
                resolveBestContext(),
                NotifyHistoryStore.CHANNEL_VA,
                NotifyHistoryStore.DIR_INCOMING,
                pkg,
                appName,
                peerId,
                lookupDeviceNameCached(peerId),
                title,
                content,
                lookupDeviceTransportCached(peerId),
                NotifyHistoryStore.STATUS_RECEIVED,
                "已收到 · " + modeLabel,
                tag != null ? tag : "",
                coalesceKey,
                coalesceWindowMs,
                inDebug
        );
    }

    private static String resolveTargetDeviceIdFromArgs(Object[] args, int extraIdx) {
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

    private static void cacheIncomingPeer(
            String peerId,
            String pkg,
            String appName,
            String title,
            String content,
            String renderHint
    ) {
        if (pkg == null || pkg.isEmpty()) return;
        RecentIncomingPeer entry = new RecentIncomingPeer(peerId, appName, renderHint, System.currentTimeMillis());
        synchronized (sRecentIncomingPeers) {
            sRecentIncomingPeers.put(pkg + "\u0000" + safeStr(title) + "\u0000" + safeStr(content), entry);
            if (title != null && !title.isEmpty()) {
                sRecentIncomingPeers.put(pkg + "\u0000" + title, entry);
            }
            sRecentIncomingPeers.put("pkg:" + pkg, entry);
            while (sRecentIncomingPeers.size() > 64) {
                Iterator<String> it = sRecentIncomingPeers.keySet().iterator();
                if (!it.hasNext()) break;
                it.next();
                it.remove();
            }
        }
    }

    private static RecentIncomingPeer findIncomingPeer(String pkg, String title, String content) {
        long now = System.currentTimeMillis();
        synchronized (sRecentIncomingPeers) {
            RecentIncomingPeer hit = getValidPeerLocked(pkg + "\u0000" + safeStr(title) + "\u0000" + safeStr(content), now);
            if (hit != null) return hit;
            if (title != null && !title.isEmpty()) {
                hit = getValidPeerLocked(pkg + "\u0000" + title, now);
                if (hit != null) return hit;
            }
            if (pkg != null && !pkg.isEmpty()) {
                return getValidPeerLocked("pkg:" + pkg, now);
            }
            return null;
        }
    }

    private static RecentIncomingPeer getValidPeerLocked(String key, long now) {
        RecentIncomingPeer p = sRecentIncomingPeers.get(key);
        if (p == null) return null;
        if (now - p.seenAtMs > INCOMING_PEER_TTL_MS) {
            sRecentIncomingPeers.remove(key);
            return null;
        }
        return p;
    }

    private static String lookupDeviceNameCached(String deviceId) {
        if (deviceId == null || deviceId.trim().isEmpty()) return "";
        synchronized (sDeviceNameCache) {
            String v = sDeviceNameCache.get(deviceId.trim());
            return v != null ? v : "";
        }
    }

    private static boolean isContinuityOnlyPeer(String peerId) {
        if (MilinkNotificationHelper.isPadBuild()) {
            return true;
        }
        if (peerId == null) return false;
        String norm = peerId.trim().toLowerCase();
        if (norm.isEmpty()) return false;
        return norm.startsWith("v1:1:") || norm.startsWith("pad_")
                || norm.startsWith("v1:3:") || norm.startsWith("mac_")
                || norm.startsWith("v1:4:") || norm.startsWith("pc_");
    }

    private static String resolveDeviceTransport(
            String peerId,
            boolean continuityReachable,
            boolean mitalkOnline
    ) {
        if (isContinuityOnlyPeer(peerId)) {
            return NotifyHistoryStore.TRANSPORT_NEARBY;
        }
        if (continuityReachable) {
            return NotifyHistoryStore.TRANSPORT_NEARBY;
        }
        if (mitalkOnline) {
            return NotifyHistoryStore.TRANSPORT_CLOUD;
        }
        return "voiceassist";
    }

    private static void cacheDeviceMetadata(Object dev) {
        if (dev == null) return;
        String id = callString(dev, "getDeviceId").trim();
        String name = callString(dev, "getName").trim();
        if (id.isEmpty()) return;
        if (!name.isEmpty()) {
            synchronized (sDeviceNameCache) {
                sDeviceNameCache.put(id, name);
            }
        }
        boolean mitalkOnline = false;
        boolean continuityReachable = false;
        Object status = callObj(dev, "getStatus");
        if (status != null) {
            mitalkOnline = callBool(status, "getMitalkOnline");
            continuityReachable = callBool(status, "getContinuityReachable");
        }
        String t = resolveDeviceTransport(id, continuityReachable, mitalkOnline);
        synchronized (sDeviceTransportCache) {
            sDeviceTransportCache.put(id, t);
        }
    }

    private static String lookupDeviceTransportCached(String deviceId) {
        String cleanId = deviceId != null ? deviceId.trim() : "";
        if (!cleanId.isEmpty()) {
            if (isContinuityOnlyPeer(cleanId)) {
                return NotifyHistoryStore.TRANSPORT_NEARBY;
            }
            synchronized (sDeviceTransportCache) {
                String v = sDeviceTransportCache.get(cleanId);
                if (v != null && !v.isEmpty() && !"voiceassist".equals(v)) return v;
            }
            warmDeviceCacheAsync(false);
            synchronized (sDeviceTransportCache) {
                String v = sDeviceTransportCache.get(cleanId);
                if (v != null && !v.isEmpty()) return v;
            }
        }
        return "voiceassist";
    }

    private static String charSequenceToString(CharSequence cs) {
        return cs != null ? cs.toString() : "";
    }

    private static String safeStr(String s) {
        return s != null ? s : "";
    }

    public static Context getAppContext() {
        return sAppContext;
    }

    /**
     * 查找 NotificationForwardListener 覆写的 onNotificationPosted 方法，
     * 优先匹配单参数 onNotificationPosted(StatusBarNotification)，回退双参数重载。
     */
    public static Method findOnNotificationPostedMethod(Class<?> listenerCls) {
        return findNotificationListenerCallbackMethod(listenerCls, "onNotificationPosted");
    }

    /**
     * 查找 NotificationForwardListener 覆写的 onNotificationRemoved 方法，
     * 优先匹配单参数 onNotificationRemoved(StatusBarNotification)，回退多参数重载。
     */
    public static Method findOnNotificationRemovedMethod(Class<?> listenerCls) {
        return findNotificationListenerCallbackMethod(listenerCls, "onNotificationRemoved");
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

    public static void beginOutgoingPost(StatusBarNotification sbn) {
        boolean isFocus = false;
        if (sbn != null) {
            String pkg = safeStr(sbn.getPackageName());
            String tag = sbn.getTag();
            if (!BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkg)
                    && (tag == null || !tag.startsWith("nf:"))) {
                isFocus = FocusIslandSyncHelper.isFocusNotification(sbn);
                Notification n = sbn.getNotification();
                if (n != null && n.contentIntent != null) {
                    cacheOutgoingIntent(sbn.getKey(), pkg, n.contentIntent);
                }
            }
        }
        sCurrentOutgoingIsFocus.set(isFocus);
    }

    public static void endOutgoingPost() {
        sCurrentOutgoingIsFocus.remove();
    }

    /**
     * 平板端点击通知后会几乎同时发出 notif.click IM 与 startRemoteMirrorDisplayByMiclaw：
     * 在小爱侧异步工作线程短暂等待，给手机端 PendingIntent 落地深层页留出缓冲窗口。
     */
    public static void handleMirrorResolverCallIfNeeded(String authority, String method, Bundle extras) {
        if (!"com.xiaomi.mirror.callprovider".equals(authority)
                || !"startRemoteMirrorDisplayByMiclaw".equals(method)
                || extras == null) {
            return;
        }
        if (extras.getBoolean("mmfDelayed", false)) {
            return;
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            extras.putBoolean("mmfDelayed", true);
            SystemClock.sleep(280L);
        }
    }

    private static void cacheOutgoingIntent(String notifKey, String pkg, PendingIntent intent) {
        if (intent == null) return;
        String cleanKey = safeStr(notifKey).trim();
        String cleanPkg = safeStr(pkg).trim();
        long now = System.currentTimeMillis();
        CachedOutgoingIntent entry = new CachedOutgoingIntent(cleanKey, cleanPkg, intent, now);
        synchronized (sOutgoingIntentByKey) {
            if (!cleanKey.isEmpty()) {
                sOutgoingIntentByKey.put(cleanKey, entry);
                while (sOutgoingIntentByKey.size() > MAX_SENT_FOCUS_RECORDS) {
                    Iterator<String> it = sOutgoingIntentByKey.keySet().iterator();
                    if (!it.hasNext()) break;
                    it.next();
                    it.remove();
                }
            }
            if (!cleanPkg.isEmpty()) {
                sOutgoingIntentByPkg.put(cleanPkg, entry);
                while (sOutgoingIntentByPkg.size() > MAX_SENT_FOCUS_RECORDS) {
                    Iterator<String> it = sOutgoingIntentByPkg.keySet().iterator();
                    if (!it.hasNext()) break;
                    it.next();
                    it.remove();
                }
            }
        }
    }

    /**
     * 手机侧 NotificationForwardListener.onNotificationRemoved 回调：
     * 若移除的通知曾成功转发为超级岛，则向同源目标设备发送轻量化撤回同步，清除平板端僵尸岛。
     */
    public static void handleOutgoingNotificationRemoved(Object listener, StatusBarNotification sbn) {
        if (sbn == null || !FocusIslandSyncHelper.isEnabled()) return;
        String pkg = safeStr(sbn.getPackageName());
        if (BridgeProtocol.VOICEASSIST_PACKAGE.equals(pkg)) return;
        String tag = sbn.getTag();
        if (tag != null && (tag.startsWith("nf:") || tag.startsWith("nf_summary:"))) return;

        final String notifKey = safeStr(sbn.getKey()).trim();
        if (notifKey.isEmpty()) return;

        final SentFocusRecord record;
        synchronized (sSentFocusRecords) {
            record = sSentFocusRecords.remove(notifKey);
        }
        if (record == null || record.targets.isEmpty() || sDeviceService == null) {
            return;
        }

        final Object service = sDeviceService;
        final Object listenerRef = listener != null ? listener : sForwardListener;
        sBgSendExecutor.execute(() -> {
            // 略微延迟以避开部分应用“先 cancel 再立刻重发同 key”的瞬态替换
            SystemClock.sleep(150L);
            if (isNotificationKeyStillActive(listenerRef, notifKey)) {
                synchronized (sSentFocusRecords) {
                    sSentFocusRecords.put(notifKey, record);
                }
                return;
            }
            sendFocusRemovePacket(service, record);
        });
    }

    private static boolean isNotificationKeyStillActive(Object listener, String notifKey) {
        if (!(listener instanceof NotificationListenerService) || notifKey == null || notifKey.isEmpty()) {
            return false;
        }
        try {
            StatusBarNotification[] active = ((NotificationListenerService) listener).getActiveNotifications();
            if (active == null) return false;
            for (StatusBarNotification item : active) {
                if (item != null && notifKey.equals(item.getKey())) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void trackSentFocusRecord(
            Object[] args,
            int extraIdx,
            JSONObject rpcParams,
            JSONObject notifJson
    ) {
        String notifKey = safeStr(notifJson.optString("notificationKey", "")).trim();
        String pkg = safeStr(notifJson.optString("packageName", "")).trim();
        String targetDeviceId = resolveTargetDeviceIdFromArgs(args, extraIdx);
        if (notifKey.isEmpty() || pkg.isEmpty() || targetDeviceId.isEmpty()) return;

        String srcTag = safeStr(notifJson.optString("notificationTag", ""));
        int srcId = notifJson.optInt("notificationId", 0);
        String sourceDeviceId = safeStr(rpcParams.optString("sourceDeviceId", "")).trim();
        String sourceDeviceName = safeStr(rpcParams.optString("sourceDeviceName", "")).trim();
        int channel = 3;
        if (extraIdx + 1 < args.length && args[extraIdx + 1] instanceof Integer) {
            channel = (Integer) args[extraIdx + 1];
        }
        long now = System.currentTimeMillis();
        synchronized (sSentFocusRecords) {
            SentFocusRecord rec = sSentFocusRecords.get(notifKey);
            if (rec == null || (now - rec.updatedAtMs) > SENT_FOCUS_TTL_MS || rec.srcId != srcId) {
                rec = new SentFocusRecord(notifKey, pkg, srcTag, srcId, sourceDeviceId, sourceDeviceName, now);
                sSentFocusRecords.put(notifKey, rec);
            }
            rec.addTarget(targetDeviceId, channel);
            while (sSentFocusRecords.size() > MAX_SENT_FOCUS_RECORDS) {
                Iterator<String> it = sSentFocusRecords.keySet().iterator();
                if (!it.hasNext()) break;
                it.next();
                it.remove();
            }
        }
    }

    private static void sendFocusRemovePacket(Object deviceService, SentFocusRecord record) {
        try {
            Method sendMethod = findPrimarySendMessageMethod(deviceService.getClass());
            if (sendMethod == null) return;
            ClassLoader cl = deviceService.getClass().getClassLoader();
            Class<?> contCls = cl.loadClass("kotlin.coroutines.Continuation");
            Class<?> emptyCtxCls = cl.loadClass("kotlin.coroutines.EmptyCoroutineContext");
            final Object emptyCtx = emptyCtxCls.getField("INSTANCE").get(null);
            Object noOpCont = Proxy.newProxyInstance(cl, new Class<?>[]{contCls}, (proxy, m, a) -> {
                if ("getContext".equals(m.getName())) return emptyCtx;
                return null;
            });

            String sourceDev = record.sourceDeviceId;
            if (sourceDev.isEmpty()) {
                sourceDev = callString(deviceService, "getLocalDeviceId");
            }
            if (sourceDev.isEmpty()) return;

            for (SentTargetChannel target : record.targets) {
                String uuid = UUID.randomUUID().toString();
                String shortId = uuid.length() >= 8 ? uuid.substring(0, 8) : uuid;

                JSONObject notifObj = new JSONObject();
                notifObj.put("packageName", record.pkg);
                notifObj.put("notificationId", record.srcId);
                notifObj.put("notificationTag", record.srcTag);
                notifObj.put("notificationKey", record.notifKey);
                notifObj.put("mmfAction", "remove");

                JSONObject rpcParams = new JSONObject();
                rpcParams.put("sourceDeviceId", sourceDev);
                if (!record.sourceDeviceName.isEmpty()) {
                    rpcParams.put("sourceDeviceName", record.sourceDeviceName);
                }
                rpcParams.put("forwardId", "nf_rm_" + shortId);
                rpcParams.put("notification", notifObj);

                JSONObject paramsObj = new JSONObject();
                paramsObj.put("messageId", uuid);
                paramsObj.put("role", "agent");
                paramsObj.put("parts", new JSONArray().put(new JSONObject().put("kind", "text").put("text", "")));
                paramsObj.put("rpccallMethod", "notif.forward");
                paramsObj.put("rpccallParams", rpcParams);
                paramsObj.put("metadata", new JSONObject());

                JSONObject envelope = new JSONObject();
                envelope.put("jsonrpc", "2.0");
                envelope.put("id", System.currentTimeMillis());
                envelope.put("method", "rpc/call");
                envelope.put("params", paramsObj);

                JSONObject root = new JSONObject();
                root.put("linkType", "a2a-task");
                root.put("mid", "mmf_rm_" + shortId);
                root.put("fromDevice", sourceDev);
                root.put("toDevices", new JSONArray().put(target.deviceId));
                root.put("envelope", envelope);

                sendMethod.invoke(
                        deviceService,
                        "",
                        Collections.singletonList(target.deviceId),
                        root.toString(),
                        target.channel,
                        noOpCont
                );
            }
        } catch (Throwable ignored) {
        }
    }

    private static Method findPrimarySendMessageMethod(Class<?> deviceServiceCls) {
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

    /**
     * 查找 NotifClickRpcHandler (em.b 或动态 DEX 解析) 的 findPendingIntent(String) 方法。
     */
    public static Method findNotifClickPendingIntentMethod(ClassLoader cl) {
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

    /**
     * 当超级小爱 findPendingIntent(notificationKey) 因通知 key 更新/替换而返回 null 时，
     * 依次从当前活跃同包名焦点/普通通知与近期缓存中找回有效 PendingIntent，避免跨屏退化为只打开首页。
     */
    public static PendingIntent resolveFallbackPendingIntent(String notifKey, PendingIntent original) {
        if (original != null || notifKey == null || notifKey.trim().isEmpty()) {
            return original;
        }
        String cleanKey = notifKey.trim();
        CachedOutgoingIntent byKey;
        long now = System.currentTimeMillis();
        synchronized (sOutgoingIntentByKey) {
            byKey = sOutgoingIntentByKey.get(cleanKey);
        }
        String targetPkg = byKey != null ? byKey.pkg : extractPkgFromAndroidNotifKey(cleanKey);

        Object listener = sForwardListener;
        if (listener instanceof NotificationListenerService && !targetPkg.isEmpty()) {
            try {
                StatusBarNotification[] active = ((NotificationListenerService) listener).getActiveNotifications();
                if (active != null) {
                    PendingIntent focusMatch = null;
                    PendingIntent latestMatch = null;
                    long latestFocusTime = Long.MIN_VALUE;
                    long latestTime = Long.MIN_VALUE;
                    for (StatusBarNotification sbn : active) {
                        if (sbn == null || !targetPkg.equals(sbn.getPackageName())) continue;
                        Notification n = sbn.getNotification();
                        if (n == null || n.contentIntent == null) continue;
                        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                        long pt = sbn.getPostTime();
                        if (FocusIslandSyncHelper.isFocusNotification(sbn)) {
                            if (pt >= latestFocusTime) {
                                latestFocusTime = pt;
                                focusMatch = n.contentIntent;
                            }
                        } else if (pt >= latestTime) {
                            latestTime = pt;
                            latestMatch = n.contentIntent;
                        }
                    }
                    if (focusMatch != null) return focusMatch;
                    if (latestMatch != null) return latestMatch;
                }
            } catch (Throwable ignored) {
            }
        }

        if (byKey != null && byKey.contentIntent != null && (now - byKey.updatedAtMs) <= INTENT_CACHE_TTL_MS) {
            return byKey.contentIntent;
        }
        if (!targetPkg.isEmpty()) {
            synchronized (sOutgoingIntentByKey) {
                CachedOutgoingIntent byPkg = sOutgoingIntentByPkg.get(targetPkg);
                if (byPkg != null && byPkg.contentIntent != null
                        && (now - byPkg.updatedAtMs) <= INTENT_CACHE_TTL_MS) {
                    return byPkg.contentIntent;
                }
            }
        }
        return null;
    }

    private static String extractPkgFromAndroidNotifKey(String notifKey) {
        if (notifKey == null || notifKey.isEmpty()) return "";
        // Android StatusBarNotification key 标准格式: userId|pkg|id|tag|uid
        int first = notifKey.indexOf('|');
        if (first < 0) return "";
        int second = notifKey.indexOf('|', first + 1);
        if (second <= first + 1) return "";
        return notifKey.substring(first + 1, second).trim();
    }

    /**
     * 查找 DeviceService 实现类 (fm.b) 上的 sendMessage / sendMessage-* 方法。
     */
    public static List<Method> findSendMessageMethods(Class<?> deviceServiceCls) {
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

    /**
     * 在 DeviceService.sendMessage 参数数组中定位包含 "notif.forward" 的 deviceExtra JSON 字符串下标。
     */
    public static int findNotifForwardDeviceExtraIndex(Object[] args) {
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

    /**
     * 查找 NotifForwardRpcHandler (com.aios.osbot.interconnect.rpc.a) 的 handle(fromDeviceId, rpcCall, ...) 方法。
     */
    public static List<Method> findRpcHandleMethods(Class<?> rpcCls) {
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

    public static void onSubscriptionStoreCreated(Object store) {
        if (store != null) sSubscriptionStore = store;
    }

    public static void onPermissionStoreCreated(Object store) {
        if (store != null) sPermissionStore = store;
    }

    public static void setDeviceServiceHookRegistrar(DeviceServiceHookRegistrar registrar) {
        sDeviceServiceHookRegistrar = registrar;
        Object current = sDeviceService;
        if (current != null) {
            maybeRegisterDeviceServiceHooks(current.getClass());
        }
    }

    public static boolean markDeviceServiceClassHooked(Class<?> cls) {
        return cls != null && sHookedDeviceServiceClasses.add(cls.getName());
    }

    private static void maybeRegisterDeviceServiceHooks(Class<?> cls) {
        if (cls == null) return;
        ObfuscatedClassResolver.remember(BridgeProtocol.VOICEASSIST_PACKAGE, "device_service_impl", cls.getName());
        DeviceServiceHookRegistrar registrar = sDeviceServiceHookRegistrar;
        if (registrar != null && !sHookedDeviceServiceClasses.contains(cls.getName())) {
            registrar.hookDeviceServiceClass(cls);
        }
    }

    public static void onDeviceServiceCreated(Object service) {
        if (service != null) {
            sDeviceService = service;
            maybeRegisterDeviceServiceHooks(service.getClass());
            warmDeviceCacheAsync(false);
        }
    }

    private static void warmDeviceCacheAsync(boolean force) {
        final Context ctx = resolveBestContext();
        if (ctx == null || sDeviceService == null) return;
        sBgWarmExecutor.execute(() -> ensureDeviceCacheWarm(ctx, force));
    }

    public static void onManageToolCreated(Object tool, Object[] args) {
        if (tool != null) sManageTool = tool;
        if (args == null) return;
        for (Object arg : args) {
            if (arg == null) continue;
            String cn = arg.getClass().getName();
            if (CLS_SUB_STORE.equals(cn)) {
                sSubscriptionStore = arg;
            } else if (CLS_PERM_STORE.equals(cn)) {
                sPermissionStore = arg;
            } else if (arg instanceof Context && sAppContext == null) {
                sAppContext = ((Context) arg).getApplicationContext();
            } else if (hasMethod(arg.getClass(), "getDeviceList") && hasMethod(arg.getClass(), "getLocalDeviceId")) {
                onDeviceServiceCreated(arg);
            }
        }
    }

    public static boolean shouldBypassLockScreenRestriction() {
        return FeatureConfig.isEnabled(
                FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN,
                FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN)
        );
    }

    public static boolean shouldBypassLockScreenForCurrentPost() {
        if (shouldBypassLockScreenRestriction()) {
            return true;
        }
        return Boolean.TRUE.equals(sCurrentOutgoingIsFocus.get())
                && FocusIslandSyncHelper.isEnabled()
                && FeatureConfig.isEnabled(
                        FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS,
                        FeatureConfig.getDefaultValue(FeatureConfig.KEY_BYPASS_VA_LOCKSCREEN_FOCUS)
                );
    }

    /**
     * 定位 NotificationForwardListener 的锁屏/息屏门禁判定方法（q()Z），支持 R8 方法名变化后的特征回退匹配。
     */
    public static Method findLockOrScreenOffCheckMethod(Class<?> listenerCls) {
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

    public static void onForwardListenerCreated(Object listener) {
        if (listener == null) return;
        sForwardListener = listener;
        for (Field f : listener.getClass().getDeclaredFields()) {
            try {
                f.setAccessible(true);
                Object v = f.get(listener);
                if (v == null) continue;
                String cn = v.getClass().getName();
                if (CLS_SUB_STORE.equals(cn)) {
                    sSubscriptionStore = v;
                } else if (hasMethod(v.getClass(), "getDeviceList") && hasMethod(v.getClass(), "getLocalDeviceId")) {
                    onDeviceServiceCreated(v);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static Bundle handleProviderCall(ContentProvider provider, String method, String arg, Bundle extras) {
        if (!BridgeProtocol.CALL_METHOD_BRIDGE.equals(method)) {
            return null;
        }
        Context context = provider != null ? provider.getContext() : null;
        if (context != null) captureAppContext(context);
        if (!BridgeProtocol.isAuthorizedCaller(context)) {
            return BridgeProtocol.errorBundle("unauthorized caller");
        }
        String action = extras != null ? extras.getString(BridgeProtocol.EXTRA_ACTION, "") : "";
        String payloadStr = extras != null ? extras.getString(BridgeProtocol.EXTRA_PAYLOAD, "{}") : "{}";
        try {
            ensureResolvedFromHilt(context);
            JSONObject payload = (payloadStr == null || payloadStr.trim().isEmpty())
                    ? new JSONObject()
                    : new JSONObject(payloadStr);
            switch (action) {
                case "ping":
                    return BridgeProtocol.okBundle(handlePing(context).toString());
                case "grant_nls":
                    return BridgeProtocol.okBundle(handleGrantNls(context).toString());
                case "list_devices":
                    return BridgeProtocol.okBundle(
                            handleListDevices(context, payload.optBoolean("forceRefresh", false)).toString()
                    );
                case "refresh_devices":
                    return BridgeProtocol.okBundle(handleListDevices(context, true).toString());
                case "list_rules":
                    return BridgeProtocol.okBundle(handleListRules(context).toString());
                case "upsert_rule":
                    return BridgeProtocol.okBundle(handleUpsertRule(context, payload).toString());
                case "delete_rule":
                    return BridgeProtocol.okBundle(handleDeleteRule(payload).toString());
                case "clear_rules":
                    return BridgeProtocol.okBundle(handleClearRules(payload).toString());
                case "set_rule_paused":
                    return BridgeProtocol.okBundle(handleSetRulePaused(payload).toString());
                case "set_incoming_blocked_packages":
                    return BridgeProtocol.okBundle(handleSetIncomingBlockedPackages(payload).toString());
                case "list_history":
                    return BridgeProtocol.okBundle(handleListHistory(context).toString());
                case "clear_history":
                    return BridgeProtocol.okBundle(sHistoryStore.clear(context).toString());
                case "delete_history_entry": {
                    String id = payload.optString("id", "");
                    return BridgeProtocol.okBundle(sHistoryStore.deleteEntry(context, id).toString());
                }
                case "set_history_config": {
                    Boolean enabled = payload.has("enabled") ? payload.optBoolean("enabled") : null;
                    Boolean hideContent = payload.has("hideContent") ? payload.optBoolean("hideContent") : null;
                    Boolean debugLog = payload.has("debugLog") ? payload.optBoolean("debugLog") : null;
                    return BridgeProtocol.okBundle(sHistoryStore.setConfig(context, enabled, hideContent, debugLog).toString());
                }
                default:
                    return BridgeProtocol.errorBundle("unknown voiceassist action: " + action);
            }
        } catch (Throwable t) {
            return BridgeProtocol.errorBundle(t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    /**
     * 若在冷启动瞬间构造函数 Hook 尚未全部触发，则安全扫描 VAApplication 的 Hilt SingletonC 字段中已缓存实例，
     * 或主动实例化带 fs 参数的 Store（绝不盲目调用重型 Provider）。
     */
    private static void ensureResolvedFromHilt(Context context) {
        if (context == null) return;
        if (sSubscriptionStore != null && sPermissionStore != null && sDeviceService != null) return;
        try {
            Context app = context.getApplicationContext();
            Method genComp = app.getClass().getMethod("generatedComponent");
            genComp.setAccessible(true);
            Object singletonC = genComp.invoke(app);
            if (singletonC == null) return;

            for (Field f : singletonC.getClass().getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object fieldVal = f.get(singletonC);
                    if (fieldVal == null) continue;
                    // Hilt/Dagger DoubleCheck 持有 volatile Object instance 字段
                    Object resolved = unwrapDaggerDoubleCheck(fieldVal);
                    if (resolved == null) continue;
                    String cn = resolved.getClass().getName();
                    if (sSubscriptionStore == null && CLS_SUB_STORE.equals(cn)) {
                        sSubscriptionStore = resolved;
                    } else if (sPermissionStore == null && CLS_PERM_STORE.equals(cn)) {
                        sPermissionStore = resolved;
                    } else if (sManageTool == null && CLS_MANAGE_TOOL.equals(cn)) {
                        sManageTool = resolved;
                    } else if (sDeviceService == null && hasMethod(resolved.getClass(), "getDeviceList")
                            && hasMethod(resolved.getClass(), "getLocalDeviceId")) {
                        onDeviceServiceCreated(resolved);
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static Object unwrapDaggerDoubleCheck(Object candidate) {
        if (candidate == null) return null;
        String cn = candidate.getClass().getName();
        if (CLS_SUB_STORE.equals(cn) || CLS_PERM_STORE.equals(cn) || CLS_MANAGE_TOOL.equals(cn)) {
            return candidate;
        }
        // Dagger DoubleCheck 类通常有两个字段: provider + instance(Object)
        for (Field inner : candidate.getClass().getDeclaredFields()) {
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

    private static JSONObject handlePing(Context context) throws Exception {
        JSONObject res = new JSONObject();
        res.put("alive", true);
        res.put("packageName", context.getPackageName());
        res.put("pid", android.os.Process.myPid());
        res.put("sdkInt", Build.VERSION.SDK_INT);
        res.put("hasStore", sSubscriptionStore != null);
        res.put("hasPermissionStore", sPermissionStore != null);
        res.put("hasDeviceService", sDeviceService != null);
        res.put("hasManageTool", sManageTool != null);
        res.put("hasListener", sForwardListener != null);
        res.put("nlsGranted", isNlsGranted(context));

        String localId = "";
        if (sDeviceService != null) {
            try {
                Object v = sDeviceService.getClass().getMethod("getLocalDeviceId").invoke(sDeviceService);
                if (v != null) localId = v.toString();
            } catch (Throwable ignored) {
            }
        }
        res.put("localDeviceId", localId);
        res.put("localDeviceName", resolveLocalDeviceName(context, localId));
        BridgeProtocol.appendHostRuntimeInfo(res);
        return res;
    }

    private static JSONObject handleGrantNls(Context context) throws Exception {
        JSONObject res = new JSONObject();
        ComponentName cn = new ComponentName(context.getPackageName(), CLS_LISTENER);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) {
            res.put("granted", false);
            res.put("error", "NotificationManager unavailable");
            return res;
        }
        long token = Binder.clearCallingIdentity();
        try {
            Method setGranted = nm.getClass().getMethod("setNotificationListenerAccessGranted", ComponentName.class, boolean.class);
            setGranted.invoke(nm, cn, true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                NotificationListenerService.requestRebind(cn);
            }
        } catch (Throwable t) {
            res.put("error", t.getMessage());
        } finally {
            Binder.restoreCallingIdentity(token);
        }
        res.put("granted", isNlsGranted(context));
        return res;
    }

    private static boolean isNlsGranted(Context context) {
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return false;
            ComponentName cn = new ComponentName(context.getPackageName(), CLS_LISTENER);
            Method isGranted = nm.getClass().getMethod("isNotificationListenerAccessGranted", ComponentName.class);
            Object result = isGranted.invoke(nm, cn);
            return Boolean.TRUE.equals(result);
        } catch (Throwable t) {
            String flat = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(CLS_LISTENER);
        }
    }

    private static JSONObject handleListDevices(Context context, boolean forceRefresh) throws Exception {
        JSONObject out = new JSONObject();
        JSONArray arr = new JSONArray();
        if (sDeviceService == null) {
            out.put("devices", arr);
            out.put("warning", "deviceService 尚未初始化（可先唤醒一次超级小爱后再刷新）");
            return out;
        }
        ClassLoader cl = context.getClassLoader();
        Method listMethod = null;
        if (forceRefresh) {
            listMethod = findMethodByName(sDeviceService.getClass(), "refreshDeviceList", 1);
        }
        if (listMethod == null) {
            listMethod = findMethodByName(sDeviceService.getClass(), "getDeviceList", 1);
        }
        if (listMethod == null) {
            throw new NoSuchMethodException("getDeviceList(Continuation) not found");
        }
        Object listObj = invokeSuspend(cl, sDeviceService, listMethod);

        if (listObj instanceof List) {
            for (Object dev : (List<?>) listObj) {
                if (dev == null) continue;
                JSONObject d = new JSONObject();
                String id = callString(dev, "getDeviceId");
                String name = callString(dev, "getName");
                String source = callString(dev, "getSource");
                String continuityId = callString(dev, "getContinuityId");
                boolean current = callBool(dev, "isCurrentDevice");
                boolean online = callBool(dev, "isOnline");
                boolean mitalkOnline = false;
                boolean continuityReachable = false;
                Object status = callObj(dev, "getStatus");
                if (status != null) {
                    mitalkOnline = callBool(status, "getMitalkOnline");
                    continuityReachable = callBool(status, "getContinuityReachable");
                    if (!online) online = callBool(status, "isOnline");
                }
                boolean granted = false;
                if (sPermissionStore != null && !id.isEmpty()) {
                    try {
                        Method m = sPermissionStore.getClass().getMethod("isGranted", String.class);
                        granted = Boolean.TRUE.equals(m.invoke(sPermissionStore, id));
                    } catch (Throwable ignored) {
                    }
                }
                d.put("deviceId", id);
                d.put("name", name);
                cacheDeviceMetadata(dev);
                d.put("source", source);
                d.put("continuityId", continuityId);
                d.put("isCurrentDevice", current);
                d.put("isOnline", online);
                d.put("mitalkOnline", mitalkOnline);
                d.put("continuityReachable", continuityReachable);
                d.put("permissionGranted", granted);
                arr.put(d);
            }
        }
        out.put("devices", arr);
        return out;
    }

    private static JSONObject handleListRules(Context context) throws Exception {
        JSONObject out = new JSONObject();
        JSONArray rulesArr = new JSONArray();
        if (sSubscriptionStore != null) {
            Method getAll = sSubscriptionStore.getClass().getMethod("getAllRules");
            Object rules = getAll.invoke(sSubscriptionStore);
            if (rules instanceof List) {
                for (Object rule : (List<?>) rules) {
                    if (rule == null) continue;
                    rulesArr.put(serializeRule(rule));
                }
            }
            out.put("source", "store");
        } else {
            // 磁盘直读兜底
            File file = findJsonFile(context, "notification-subscriptions.json");
            if (file != null && file.exists()) {
                String content = readFileUtf8(file);
                if (!content.trim().isEmpty()) {
                    rulesArr = new JSONArray(content);
                }
            }
            out.put("source", "disk_fallback");
        }
        out.put("rules", rulesArr);

        JSONObject permMap = new JSONObject();
        if (sPermissionStore != null) {
            Method getAll = sPermissionStore.getClass().getMethod("getAll");
            Object map = getAll.invoke(sPermissionStore);
            if (map instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) map).entrySet()) {
                    if (entry.getKey() == null || entry.getValue() == null) continue;
                    JSONObject pObj = new JSONObject();
                    pObj.put("deviceName", callString(entry.getValue(), "getDeviceName"));
                    pObj.put("granted", callBool(entry.getValue(), "getGranted"));
                    permMap.put(entry.getKey().toString(), pObj);
                }
            }
        } else {
            File file = findJsonFile(context, "notification-forward-permissions.json");
            if (file != null && file.exists()) {
                String content = readFileUtf8(file);
                if (!content.trim().isEmpty()) {
                    permMap = new JSONObject(content);
                }
            }
        }
        out.put("permissions", permMap);

        ensurePrefsLoaded(context);
        JSONArray blockedArr = new JSONArray();
        JSONArray recentArr;
        synchronized (sPrefsLock) {
            for (String pkg : sBlockedIncomingPackages) {
                blockedArr.put(pkg);
            }
            recentArr = recentIncomingAppsToJsonLocked();
        }
        out.put("blockedIncomingPackages", blockedArr);
        out.put("recentIncomingApps", recentArr);
        return out;
    }

    private static JSONObject handleUpsertRule(Context context, JSONObject payload) throws Exception {
        ensureStoreAvailable();
        ClassLoader cl = context.getClassLoader();

        String sourceId = payload.optString("sourceDeviceId", "");
        if (sourceId.isEmpty() && sDeviceService != null) {
            sourceId = String.valueOf(sDeviceService.getClass().getMethod("getLocalDeviceId").invoke(sDeviceService));
        }
        if (sourceId.isEmpty()) {
            throw new IllegalStateException("未获取到本机设备 ID，请确认设备互联与小爱连接服务已初始化");
        }
        String unifiedSourceName = resolveLocalDeviceName(context, sourceId);
        String payloadSourceName = payload.optString("sourceDeviceName", "");
        String sourceName = (!unifiedSourceName.isEmpty() && !"本机".equals(unifiedSourceName))
                ? unifiedSourceName
                : (!payloadSourceName.isEmpty() ? payloadSourceName : "本机");

        String targetId = payload.getString("targetDeviceId");
        String targetName = payload.optString("targetDeviceName", targetId);
        String ruleText = payload.optString("ruleText", "自定义通知转发规则");

        Class<?> deviceRefCls = cl.loadClass("com.aios.osbot.tools.notification.DeviceRef");
        Constructor<?> deviceRefCtor = deviceRefCls.getConstructor(String.class, String.class);
        Object sourceRef = deviceRefCtor.newInstance(sourceId, sourceName);
        Object targetRef = deviceRefCtor.newInstance(targetId, targetName);

        // 先授予目标设备转发授权
        if (sPermissionStore != null) {
            Method grant = sPermissionStore.getClass().getMethod("grant", deviceRefCls);
            grant.invoke(sPermissionStore, targetRef);
        }

        // 构造 NotificationRuleFilter(List<AndGroup>, String ruleText)
        Class<?> condCls = cl.loadClass("com.aios.osbot.tools.notification.Condition");
        Constructor<?> condCtor = condCls.getConstructor(String.class, String.class, String.class);
        Class<?> andGroupCls = cl.loadClass("com.aios.osbot.tools.notification.AndGroup");
        Constructor<?> andGroupCtor = andGroupCls.getConstructor(List.class);
        Class<?> filterCls = cl.loadClass("com.aios.osbot.tools.notification.NotificationRuleFilter");
        Constructor<?> filterCtor = filterCls.getConstructor(List.class, String.class);

        List<Object> andGroupObjects = new ArrayList<>();
        JSONArray groupsArr = payload.optJSONArray("andGroups");
        if (groupsArr != null) {
            for (int g = 0; g < groupsArr.length(); g++) {
                JSONObject groupJson = groupsArr.getJSONObject(g);
                JSONArray branchesArr = groupJson.optJSONArray("branches");
                List<List<Object>> branchList = new ArrayList<>();
                if (branchesArr != null) {
                    for (int b = 0; b < branchesArr.length(); b++) {
                        JSONArray condArr = branchesArr.getJSONArray(b);
                        List<Object> condList = new ArrayList<>();
                        for (int c = 0; c < condArr.length(); c++) {
                            JSONObject cj = condArr.getJSONObject(c);
                            condList.add(condCtor.newInstance(
                                    cj.getString("field"),
                                    cj.getString("op"),
                                    cj.getString("value")
                            ));
                        }
                        if (!condList.isEmpty()) {
                            branchList.add(condList);
                        }
                    }
                }
                if (!branchList.isEmpty()) {
                    andGroupObjects.add(andGroupCtor.newInstance(branchList));
                }
            }
        }

        Object filterObj = filterCtor.newInstance(andGroupObjects, ruleText);
        Method setRule = sSubscriptionStore.getClass().getMethod("setRule", deviceRefCls, deviceRefCls, filterCls);
        String ruleId = String.valueOf(setRule.invoke(sSubscriptionStore, sourceRef, targetRef, filterObj));

        ensurePrefsLoaded(context);
        boolean paused = false;
        String oldRuleId = payload.optString("oldRuleId", "").trim();
        synchronized (sPrefsLock) {
            if (!oldRuleId.isEmpty() && !oldRuleId.equals(ruleId)) {
                sPausedRuleIds.remove(oldRuleId);
            }
            if (payload.has("paused")) {
                paused = payload.optBoolean("paused", false);
                if (paused) {
                    sPausedRuleIds.add(ruleId);
                } else {
                    sPausedRuleIds.remove(ruleId);
                }
            } else {
                paused = sPausedRuleIds.contains(ruleId);
            }
            persistStringSetLocked(KEY_PAUSED_RULE_IDS, sPausedRuleIds);
        }

        // 顺手确保 NotificationForwardListener 通知监听权限已就绪
        boolean nlsGranted = isNlsGranted(context);
        if (!nlsGranted) {
            handleGrantNls(context);
            nlsGranted = isNlsGranted(context);
        }

        JSONObject out = new JSONObject();
        out.put("ruleId", ruleId);
        out.put("paused", paused);
        out.put("nlsGranted", nlsGranted);
        return out;
    }

    private static JSONObject handleDeleteRule(JSONObject payload) throws Exception {
        ensureStoreAvailable();
        ensurePrefsLoaded(null);
        String ruleId = payload.optString("ruleId", "").trim();
        String src = payload.optString("sourceDeviceId", "");
        String dst = payload.optString("targetDeviceId", "");
        boolean deleted;
        if (!ruleId.isEmpty()) {
            Method removeRule = sSubscriptionStore.getClass().getMethod("removeRule", String.class);
            deleted = Boolean.TRUE.equals(removeRule.invoke(sSubscriptionStore, ruleId));
        } else {
            Method deleteByTarget = sSubscriptionStore.getClass().getMethod("deleteByTarget", String.class, String.class);
            deleted = Boolean.TRUE.equals(deleteByTarget.invoke(sSubscriptionStore, src, dst));
        }
        synchronized (sPrefsLock) {
            boolean changed = !ruleId.isEmpty() && sPausedRuleIds.remove(ruleId);
            if (!dst.isEmpty()) {
                pruneMissingPausedRuleIdsLocked();
                changed = true;
            }
            if (changed) {
                persistStringSetLocked(KEY_PAUSED_RULE_IDS, sPausedRuleIds);
            }
        }
        String revokeTargetId = payload.optString("revokeTargetId", "").trim();
        boolean revoked = false;
        if (!revokeTargetId.isEmpty() && sPermissionStore != null && !hasRemainingRuleForTarget(revokeTargetId)) {
            Method revoke = sPermissionStore.getClass().getMethod("revoke", String.class);
            revoke.invoke(sPermissionStore, revokeTargetId);
            revoked = true;
        }
        JSONObject out = new JSONObject();
        out.put("deleted", deleted);
        out.put("revoked", revoked);
        return out;
    }

    private static boolean hasRemainingRuleForTarget(String targetDeviceId) {
        if (sSubscriptionStore == null || targetDeviceId == null || targetDeviceId.isEmpty()) {
            return false;
        }
        try {
            Object rules = sSubscriptionStore.getClass().getMethod("getAllRules").invoke(sSubscriptionStore);
            if (rules instanceof List) {
                for (Object rule : (List<?>) rules) {
                    if (rule == null) continue;
                    Object dst = callObj(rule, "getTarget");
                    if (dst != null && targetDeviceId.equals(callString(dst, "getDeviceId"))) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void pruneMissingPausedRuleIdsLocked() {
        if (sSubscriptionStore == null || sPausedRuleIds.isEmpty()) return;
        try {
            Object rules = sSubscriptionStore.getClass().getMethod("getAllRules").invoke(sSubscriptionStore);
            if (rules instanceof List) {
                Set<String> existingIds = new HashSet<>();
                for (Object rule : (List<?>) rules) {
                    if (rule == null) continue;
                    String id = callString(rule, "getRuleId").trim();
                    if (!id.isEmpty()) existingIds.add(id);
                }
                sPausedRuleIds.retainAll(existingIds);
            }
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject handleClearRules(JSONObject payload) throws Exception {
        ensureStoreAvailable();
        ensurePrefsLoaded(null);
        sSubscriptionStore.getClass().getMethod("clearAll").invoke(sSubscriptionStore);
        synchronized (sPrefsLock) {
            if (!sPausedRuleIds.isEmpty()) {
                sPausedRuleIds.clear();
                persistStringSetLocked(KEY_PAUSED_RULE_IDS, sPausedRuleIds);
            }
        }
        boolean revokePermissions = payload.optBoolean("revokePermissions", true);
        if (revokePermissions && sPermissionStore != null) {
            try {
                Method getAll = sPermissionStore.getClass().getMethod("getAll");
                Object map = getAll.invoke(sPermissionStore);
                if (map instanceof Map) {
                    Method revoke = sPermissionStore.getClass().getMethod("revoke", String.class);
                    List<String> keys = new ArrayList<>();
                    for (Object k : ((Map<?, ?>) map).keySet()) {
                        if (k != null) keys.add(k.toString());
                    }
                    for (String targetId : keys) {
                        revoke.invoke(sPermissionStore, targetId);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        JSONObject out = new JSONObject();
        out.put("cleared", true);
        return out;
    }

    private static JSONObject handleSetRulePaused(JSONObject payload) throws Exception {
        ensurePrefsLoaded(null);
        String ruleId = payload.getString("ruleId").trim();
        boolean paused = payload.optBoolean("paused", false);
        synchronized (sPrefsLock) {
            if (paused) {
                sPausedRuleIds.add(ruleId);
            } else {
                sPausedRuleIds.remove(ruleId);
            }
            persistStringSetLocked(KEY_PAUSED_RULE_IDS, sPausedRuleIds);
        }
        JSONObject out = new JSONObject();
        out.put("ruleId", ruleId);
        out.put("paused", paused);
        return out;
    }

    private static JSONObject handleSetIncomingBlockedPackages(JSONObject payload) throws Exception {
        ensurePrefsLoaded(null);
        JSONArray inputArr = payload.optJSONArray("packages");
        Set<String> updated = new LinkedHashSet<>();
        if (inputArr != null) {
            for (int i = 0; i < inputArr.length(); i++) {
                String pkg = inputArr.optString(i, "").trim();
                if (!pkg.isEmpty()) {
                    updated.add(pkg);
                }
            }
        }
        synchronized (sPrefsLock) {
            sBlockedIncomingPackages.clear();
            sBlockedIncomingPackages.addAll(updated);
            persistStringSetLocked(KEY_BLOCKED_INCOMING_PKGS, sBlockedIncomingPackages);
        }
        JSONArray resultArr = new JSONArray();
        for (String pkg : updated) {
            resultArr.put(pkg);
        }
        JSONObject out = new JSONObject();
        out.put("blockedIncomingPackages", resultArr);
        return out;
    }

    private static JSONObject handleListHistory(Context context) throws Exception {
        ensureDeviceCacheWarm(context, true);
        JSONObject res = sHistoryStore.exportJson(context);
        JSONArray arr = res.optJSONArray("entries");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                String peerId = item.optString("peerId", "").trim();
                if (!peerId.isEmpty() && item.optString("peerName", "").trim().isEmpty()) {
                    String resolvedPeer = lookupDeviceNameCached(peerId);
                    if (!resolvedPeer.isEmpty()) {
                        item.put("peerName", resolvedPeer);
                    }
                }
                String transport = item.optString("transport", "").trim();
                if ((transport.isEmpty() || "voiceassist".equals(transport)) && isContinuityOnlyPeer(peerId)) {
                    item.put("transport", NotifyHistoryStore.TRANSPORT_NEARBY);
                }
                String pkg = item.optString("packageName", "").trim();
                if (!pkg.isEmpty() && item.optString("appName", "").trim().isEmpty()) {
                    String resolvedApp = resolveLocalPackageLabel(pkg);
                    if (!resolvedApp.isEmpty()) {
                        item.put("appName", resolvedApp);
                    }
                }
            }
        }
        return res;
    }

    private static void ensureDeviceCacheWarm(Context context, boolean force) {
        if (context == null || sDeviceService == null) return;
        long now = System.currentTimeMillis();
        boolean cacheEmpty;
        synchronized (sDeviceNameCache) {
            cacheEmpty = sDeviceNameCache.isEmpty();
        }
        if (!force && !cacheEmpty && (now - sDeviceCacheWarmedAtMs) < DEVICE_CACHE_TTL_MS) {
            return;
        }
        sDeviceCacheWarmedAtMs = now;
        try {
            Method listMethod = findMethodByName(sDeviceService.getClass(), "getDeviceList", 1);
            if (listMethod == null) return;
            Object listObj = invokeSuspend(context.getClassLoader(), sDeviceService, listMethod);
            if (listObj instanceof List) {
                for (Object dev : (List<?>) listObj) {
                    cacheDeviceMetadata(dev);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void ensureStoreAvailable() {
        if (sSubscriptionStore == null) {
            throw new IllegalStateException("NotificationSubscriptionStore 尚未加载，请先打开/唤醒一次超级小爱或稍后重试");
        }
    }

    private static JSONObject serializeRule(Object rule) throws Exception {
        JSONObject obj = new JSONObject();
        String ruleId = callString(rule, "getRuleId");
        obj.put("ruleId", ruleId);
        obj.put("status", callString(rule, "getStatus"));
        obj.put("paused", isRulePaused(ruleId));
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
    private static String resolveLocalDeviceName(Context context, String localDeviceId) {
        if (context == null) {
            return Build.DEVICE != null && !Build.DEVICE.isEmpty() ? Build.DEVICE : Build.MODEL;
        }
        ClassLoader cl = context.getClassLoader();

        // 1. 若 ManageNotificationTool 已实例化，直接调用原生 localDeviceDisplayName
        if (sManageTool != null && localDeviceId != null && !localDeviceId.isEmpty()) {
            try {
                Method m = findMethodByName(sManageTool.getClass(), "localDeviceDisplayName", 2);
                if (m != null) {
                    Object res = invokeSuspend(cl, sManageTool, m, localDeviceId);
                    if (res instanceof String && !((String) res).trim().isEmpty() && !"本机".equals(((String) res).trim())) {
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
        if (sDeviceService != null) {
            if (localDeviceId != null && !localDeviceId.isEmpty()) {
                try {
                    Method getDevInfo = findMethodByName(sDeviceService.getClass(), "getDeviceInfo", 2);
                    if (getDevInfo != null) {
                        Object devInfo = invokeSuspend(cl, sDeviceService, getDevInfo, localDeviceId);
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
                    Method getDevList = findMethodByName(sDeviceService.getClass(), "getDeviceList", 1);
                    if (getDevList != null) {
                        Object listObj = invokeSuspend(cl, sDeviceService, getDevList);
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

    private static Object invokeSuspend(ClassLoader cl, Object target, Method method, Object... leadingArgs) throws Exception {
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

    private static File findJsonFile(Context context, String fileName) {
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

    private static String readFileUtf8(File file) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    private static boolean hasMethod(Class<?> cls, String name) {
        for (Method m : cls.getMethods()) {
            if (name.equals(m.getName())) return true;
        }
        return false;
    }

    private static Method findMethodByName(Class<?> cls, String name, int paramCount) {
        for (Method m : cls.getMethods()) {
            if (name.equals(m.getName()) && m.getParameterTypes().length == paramCount) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Object callObj(Object target, String method) {
        try {
            Method m = target.getClass().getMethod(method);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String callString(Object target, String method) {
        Object v = callObj(target, method);
        return v != null ? v.toString() : "";
    }

    private static boolean callBool(Object target, String method) {
        Object v = callObj(target, method);
        return Boolean.TRUE.equals(v);
    }
}
