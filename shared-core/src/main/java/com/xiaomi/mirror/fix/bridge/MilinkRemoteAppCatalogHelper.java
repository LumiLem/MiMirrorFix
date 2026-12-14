package com.xiaomi.mirror.fix.bridge;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * 跨设备远程应用目录同步、分片重组、GZIP 编解码与本地缓存助手。
 */
final class MilinkRemoteAppCatalogHelper {

    static final String CLASS_MMF_APP_CATALOG = "mmf_app_catalog";
    private static final String METHOD_QUERY_APPS = "query_apps";
    private static final String METHOD_APPS_LIST = "apps_list";
    private static final String METHOD_APPS_CHUNK = "apps_chunk";
    private static final int APP_CATALOG_CHUNK_CHARS = 1200;
    private static final String PREF_REMOTE_APPS_CACHE = "mmf_remote_apps_cache";
    private static final long CACHE_FRESH_MS = 5 * 60 * 1000L;

    private static final ExecutorService IO_EXECUTOR = Executors.newCachedThreadPool();
    private static final Map<String, CountDownLatch> PENDING_APP_CATALOG_LATCHES = new ConcurrentHashMap<>();
    private static final Map<String, JSONObject> MEMORY_REMOTE_APPS = new ConcurrentHashMap<>();
    private static final Map<String, ChunkAssembly> APP_CATALOG_CHUNK_BUFFERS = new ConcurrentHashMap<>();
    private static final Map<String, String> LOCAL_APP_LABEL_CACHE = new ConcurrentHashMap<>();

    private static final class ChunkAssembly {
        final int total;
        final String[] parts;
        final long createdAt = System.currentTimeMillis();
        int received = 0;

        ChunkAssembly(int total) {
            this.total = total;
            this.parts = new String[total];
        }
    }

    private MilinkRemoteAppCatalogHelper() {
    }

    static JSONObject handleFetchRemoteApps(Context context, ClassLoader cl, JSONObject payload) throws Exception {
        String deviceId = payload.getString("deviceId");
        boolean forceRefresh = payload.optBoolean("forceRefresh", true);
        if (MilinkNotificationHelper.isPadBuild()
                && FeatureConfig.isEnabled(FeatureConfig.KEY_UNLOCK_PAD_NATIVE_NOTIFY)) {
            MilinkNotificationHelper.ensureNotificationServicesEnabled(context, cl);
        }

        JSONObject cached = readRemoteAppsCache(context, deviceId);
        if (!forceRefresh && cached != null) {
            long updatedAt = cached.optLong("updatedAt", 0L);
            if (System.currentTimeMillis() - updatedAt <= CACHE_FRESH_MS) {
                JSONObject out = new JSONObject();
                out.put("success", true);
                out.put("deviceId", deviceId);
                out.put("source", "remote_cache");
                out.put("stale", false);
                out.put("updatedAt", updatedAt);
                out.put("apps", cached.optJSONArray("apps"));
                return out;
            }
        }

        CountDownLatch latch = new CountDownLatch(1);
        PENDING_APP_CATALOG_LATCHES.put(deviceId, latch);
        String reqId = String.valueOf(System.currentTimeMillis());
        boolean sent = MilinkNotificationHelper.publishContinuityTransMessage(
                context,
                cl,
                deviceId,
                CLASS_MMF_APP_CATALOG,
                METHOD_QUERY_APPS,
                Collections.singletonMap("reqId", reqId)
        );
        boolean arrived = sent && latch.await(6000, TimeUnit.MILLISECONDS);
        PENDING_APP_CATALOG_LATCHES.remove(deviceId, latch);

        if (arrived) {
            JSONObject live = readRemoteAppsCache(context, deviceId);
            if (live != null) {
                JSONObject out = new JSONObject();
                out.put("success", true);
                out.put("deviceId", deviceId);
                out.put("source", "remote_live");
                out.put("stale", false);
                out.put("updatedAt", live.optLong("updatedAt", System.currentTimeMillis()));
                out.put("apps", live.optJSONArray("apps"));
                return out;
            }
        }

        JSONObject staleCache = readRemoteAppsCache(context, deviceId);
        if (staleCache != null) {
            JSONObject out = new JSONObject();
            out.put("success", true);
            out.put("deviceId", deviceId);
            out.put("source", "remote_stale_cache");
            out.put("stale", true);
            out.put("updatedAt", staleCache.optLong("updatedAt", 0L));
            out.put("apps", staleCache.optJSONArray("apps"));
            return out;
        }

        JSONObject out = new JSONObject();
        out.put("success", false);
        out.put("deviceId", deviceId);
        out.put("source", "unavailable");
        out.put("stale", false);
        out.put("updatedAt", 0L);
        out.put("apps", new JSONArray());
        out.put("message", sent
                ? "对方设备暂未响应应用列表请求（可能离线或未启用本模块）"
                : "当前跨设备连接未就绪，请确认对方在局域网内并开启互联");
        return out;
    }

    static boolean handleCatalogMessage(
            Context context,
            ClassLoader cl,
            String senderDeviceId,
            Object entity,
            Class<?> entityCls,
            String methodName
    ) throws Exception {
        Method getMethod = entityCls.getMethod("get", String.class);
        if (METHOD_QUERY_APPS.equals(methodName) && !TextUtils.isEmpty(senderDeviceId)) {
            final String replyTarget = senderDeviceId;
            String reqId = MilinkNotificationHelper.safeStr(getMethod.invoke(entity, "reqId"));
            if (reqId.isEmpty()) reqId = String.valueOf(System.currentTimeMillis());
            final String finalReqId = reqId;
            IO_EXECUTOR.execute(() -> {
                try {
                    String encoded = encodeAppCatalogPayload(buildLocalAppCatalogArray(context));
                    if (encoded.length() <= APP_CATALOG_CHUNK_CHARS) {
                        MilinkNotificationHelper.publishContinuityTransMessage(
                                context,
                                cl,
                                replyTarget,
                                CLASS_MMF_APP_CATALOG,
                                METHOD_APPS_LIST,
                                Collections.singletonMap("payload", encoded)
                        );
                    } else {
                        int len = encoded.length();
                        int total = (len + APP_CATALOG_CHUNK_CHARS - 1) / APP_CATALOG_CHUNK_CHARS;
                        for (int idx = 0; idx < total; idx++) {
                            int start = idx * APP_CATALOG_CHUNK_CHARS;
                            int end = Math.min(len, start + APP_CATALOG_CHUNK_CHARS);
                            Map<String, Object> fields = new LinkedHashMap<>();
                            fields.put("reqId", finalReqId);
                            fields.put("idx", String.valueOf(idx));
                            fields.put("total", String.valueOf(total));
                            fields.put("chunk", encoded.substring(start, end));
                            MilinkNotificationHelper.publishContinuityTransMessage(
                                    context,
                                    cl,
                                    replyTarget,
                                    CLASS_MMF_APP_CATALOG,
                                    METHOD_APPS_CHUNK,
                                    fields
                            );
                            if (idx + 1 < total) {
                                try {
                                    Thread.sleep(25);
                                } catch (InterruptedException ignored) {
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            });
            return true;
        }
        if (METHOD_APPS_LIST.equals(methodName) && !TextUtils.isEmpty(senderDeviceId)) {
            Object rawPayload = getMethod.invoke(entity, "payload");
            finishRemoteAppsAssembly(context, senderDeviceId, MilinkNotificationHelper.safeStr(rawPayload));
            return true;
        }
        if (METHOD_APPS_CHUNK.equals(methodName) && !TextUtils.isEmpty(senderDeviceId)) {
            String reqId = MilinkNotificationHelper.safeStr(getMethod.invoke(entity, "reqId"));
            int idx = parseIntSafe(MilinkNotificationHelper.safeStr(getMethod.invoke(entity, "idx")), -1);
            int total = parseIntSafe(MilinkNotificationHelper.safeStr(getMethod.invoke(entity, "total")), 0);
            String chunk = MilinkNotificationHelper.safeStr(getMethod.invoke(entity, "chunk"));
            if (!reqId.isEmpty() && total > 0 && idx >= 0 && idx < total) {
                String assembled = appendCatalogChunk(senderDeviceId, reqId, idx, total, chunk);
                if (assembled != null) {
                    finishRemoteAppsAssembly(context, senderDeviceId, assembled);
                }
            }
            return true;
        }
        return true;
    }

    private static void finishRemoteAppsAssembly(Context context, String senderDeviceId, String rawPayload) {
        JSONArray appsArr = decodeAppCatalogPayload(rawPayload);
        if (appsArr != null) {
            storeRemoteAppsCache(context, senderDeviceId, appsArr);
            CountDownLatch latch = PENDING_APP_CATALOG_LATCHES.remove(senderDeviceId);
            if (latch != null) {
                latch.countDown();
            }
        }
    }

    private static String appendCatalogChunk(String senderDeviceId, String reqId, int idx, int total, String chunk) {
        String key = senderDeviceId + "|" + reqId;
        long now = System.currentTimeMillis();
        synchronized (APP_CATALOG_CHUNK_BUFFERS) {
            APP_CATALOG_CHUNK_BUFFERS.entrySet().removeIf(e -> now - e.getValue().createdAt > 30_000L);
            ChunkAssembly buf = APP_CATALOG_CHUNK_BUFFERS.get(key);
            if (buf == null || buf.total != total) {
                buf = new ChunkAssembly(total);
                APP_CATALOG_CHUNK_BUFFERS.put(key, buf);
            }
            if (buf.parts[idx] == null) {
                buf.parts[idx] = chunk;
                buf.received++;
            }
            if (buf.received < buf.total) {
                return null;
            }
            APP_CATALOG_CHUNK_BUFFERS.remove(key);
            StringBuilder sb = new StringBuilder(buf.total * APP_CATALOG_CHUNK_CHARS);
            for (int i = 0; i < buf.total; i++) {
                if (buf.parts[i] != null) sb.append(buf.parts[i]);
            }
            return sb.toString();
        }
    }

    private static int parseIntSafe(String s, int fallback) {
        try {
            return (int) Double.parseDouble(s);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static JSONArray buildLocalAppCatalogArray(Context context) {
        JSONArray result = new JSONArray();
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) return result;
            Set<String> launchable = new LinkedHashSet<>();
            try {
                Intent mainIntent = new Intent(Intent.ACTION_MAIN);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);
                if (resolved != null) {
                    for (ResolveInfo ri : resolved) {
                        if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                            launchable.add(ri.activityInfo.packageName);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }

            List<ApplicationInfo> allApps = pm.getInstalledApplications(0);
            if (allApps == null) return result;
            List<Object[]> entries = new ArrayList<>();
            for (ApplicationInfo ai : allApps) {
                if (ai == null || TextUtils.isEmpty(ai.packageName)) continue;
                String pkg = ai.packageName;
                boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                boolean isUpdatedSystem = (ai.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
                boolean systemOnly = isSystem && !isUpdatedSystem;
                if (systemOnly && !launchable.contains(pkg) && !"com.android.mms".equals(pkg)) {
                    continue;
                }
                String label = pkg;
                try {
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (!TextUtils.isEmpty(cs)) {
                        label = cs.toString();
                    }
                } catch (Throwable ignored) {
                }
                entries.add(new Object[]{pkg, label, systemOnly ? 1 : 0});
            }
            Collections.sort(entries, new Comparator<Object[]>() {
                @Override
                public int compare(Object[] a, Object[] b) {
                    int sysCmp = Integer.compare((Integer) a[2], (Integer) b[2]);
                    if (sysCmp != 0) return sysCmp;
                    return ((String) a[1]).compareToIgnoreCase((String) b[1]);
                }
            });
            for (Object[] item : entries) {
                JSONArray row = new JSONArray();
                row.put(item[0]);
                row.put(item[1]);
                row.put(item[2]);
                result.put(row);
            }
        } catch (Throwable ignored) {
        }
        return result;
    }

    private static String encodeAppCatalogPayload(JSONArray compactRows) {
        try {
            byte[] raw = compactRows.toString().getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (GZIPOutputStream gz = new GZIPOutputStream(bos)) {
                gz.write(raw);
            }
            return "gz:" + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
        } catch (Throwable ignored) {
            return compactRows.toString();
        }
    }

    private static JSONArray decodeAppCatalogPayload(String payload) {
        if (TextUtils.isEmpty(payload)) return null;
        try {
            String jsonText;
            if (payload.startsWith("gz:")) {
                byte[] compressed = Base64.decode(payload.substring(3), Base64.NO_WRAP);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                try (GZIPInputStream gz = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                    int n;
                    while ((n = gz.read(buf)) >= 0) {
                        bos.write(buf, 0, n);
                    }
                }
                jsonText = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            } else {
                jsonText = payload;
            }
            JSONArray rawArr = new JSONArray(jsonText);
            JSONArray normalized = new JSONArray();
            for (int i = 0; i < rawArr.length(); i++) {
                Object elem = rawArr.opt(i);
                if (elem instanceof JSONArray) {
                    JSONArray row = (JSONArray) elem;
                    String pkg = row.optString(0, "");
                    if (pkg.isEmpty()) continue;
                    JSONObject obj = new JSONObject();
                    obj.put("packageName", pkg);
                    obj.put("label", row.optString(1, pkg));
                    obj.put("isSystem", row.optInt(2, 0) != 0);
                    normalized.put(obj);
                } else if (elem instanceof JSONObject) {
                    JSONObject obj = (JSONObject) elem;
                    if (!obj.optString("packageName", "").isEmpty()) {
                        normalized.put(obj);
                    }
                }
            }
            return normalized;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void storeRemoteAppsCache(Context context, String deviceId, JSONArray apps) {
        if (context == null || TextUtils.isEmpty(deviceId) || apps == null) return;
        try {
            JSONObject cache = new JSONObject();
            cache.put("updatedAt", System.currentTimeMillis());
            cache.put("apps", apps);
            MEMORY_REMOTE_APPS.put(deviceId, cache);
            SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
            sp.edit().putString("dev_" + deviceId, cache.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject readRemoteAppsCache(Context context, String deviceId) {
        if (TextUtils.isEmpty(deviceId)) return null;
        JSONObject mem = MEMORY_REMOTE_APPS.get(deviceId);
        if (mem != null) return mem;
        if (context == null) return null;
        try {
            SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
            String raw = sp.getString("dev_" + deviceId, null);
            if (!TextUtils.isEmpty(raw)) {
                JSONObject obj = new JSONObject(raw);
                MEMORY_REMOTE_APPS.put(deviceId, obj);
                return obj;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    static void appendCachedRemoteAppSummaries(Context context, JSONObject root) {
        if (context == null || root == null) return;
        try {
            JSONObject labels = new JSONObject();
            JSONObject cachedCaches = new JSONObject();
            SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
            Map<String, ?> all = sp.getAll();
            for (Map.Entry<String, ?> entry : all.entrySet()) {
                String key = entry.getKey();
                if (key == null || !key.startsWith("dev_")) continue;
                String devId = key.substring(4);
                Object val = entry.getValue();
                if (!(val instanceof String)) continue;
                try {
                    JSONObject devObj = new JSONObject((String) val);
                    MEMORY_REMOTE_APPS.putIfAbsent(devId, devObj);
                    cachedCaches.put(devId, devObj);
                    JSONArray apps = devObj.optJSONArray("apps");
                    if (apps != null) {
                        for (int i = 0; i < apps.length(); i++) {
                            JSONObject a = apps.optJSONObject(i);
                            if (a == null) continue;
                            String p = a.optString("packageName", "");
                            String l = a.optString("label", "");
                            if (!p.isEmpty() && !l.isEmpty() && !labels.has(p)) {
                                labels.put(p, l);
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            root.put("remoteAppLabels", labels);
            root.put("remoteAppsCaches", cachedCaches);
        } catch (Throwable ignored) {
        }
    }

    static String resolveAppLabel(Context context, String pkg) {
        if (pkg == null || pkg.trim().isEmpty()) return "";
        String cleanPkg = pkg.trim();
        String cached = LOCAL_APP_LABEL_CACHE.get(cleanPkg);
        if (cached != null) return cached;

        String label = "";
        if (context != null) {
            try {
                PackageManager pm = context.getPackageManager();
                if (pm != null) {
                    ApplicationInfo ai = pm.getApplicationInfo(cleanPkg, 0);
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null && !cs.toString().trim().isEmpty() && !cleanPkg.equals(cs.toString().trim())) {
                        label = cs.toString().trim();
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (label.isEmpty() && context != null) {
            label = lookupCachedRemoteAppLabel(context, cleanPkg);
        }
        if (!label.isEmpty()) {
            LOCAL_APP_LABEL_CACHE.put(cleanPkg, label);
        }
        return label;
    }

    private static String lookupCachedRemoteAppLabel(Context context, String pkg) {
        try {
            if (MEMORY_REMOTE_APPS.isEmpty()) {
                SharedPreferences sp = context.getSharedPreferences(PREF_REMOTE_APPS_CACHE, Context.MODE_PRIVATE);
                Map<String, ?> all = sp.getAll();
                for (Map.Entry<String, ?> entry : all.entrySet()) {
                    if (entry.getKey() != null && entry.getKey().startsWith("dev_") && entry.getValue() instanceof String) {
                        MEMORY_REMOTE_APPS.putIfAbsent(entry.getKey().substring(4), new JSONObject((String) entry.getValue()));
                    }
                }
            }
            for (JSONObject devObj : MEMORY_REMOTE_APPS.values()) {
                JSONArray apps = devObj.optJSONArray("apps");
                if (apps == null) continue;
                for (int i = 0; i < apps.length(); i++) {
                    JSONObject a = apps.optJSONObject(i);
                    if (a != null && pkg.equals(a.optString("packageName", ""))) {
                        String l = a.optString("label", "").trim();
                        if (!l.isEmpty()) return l;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }
}
