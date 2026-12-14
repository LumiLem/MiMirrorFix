package com.xiaomi.mirror.fix.ui

import android.app.Activity
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class BridgeClient(private val context: Context) {

    private companion object {
        const val KEY_HISTORY_ENABLED = "history_enabled"
        const val KEY_HISTORY_HIDE_CONTENT = "history_hide_content"
        const val KEY_HISTORY_DEBUG_LOG = "history_debug_log"
        const val KEY_HISTORY_RETENTION = "history_retention_policy"
        const val KEY_VA_CLEARED_AT_MS = "history_va_cleared_at_ms"
        const val KEY_MILINK_CLEARED_AT_MS = "history_milink_cleared_at_ms"
    }

    data class BridgeResult(
        val ok: Boolean,
        val data: JSONObject = JSONObject(),
        val error: String = ""
    )

    private val connectivityMeta = listOf(
        Triple("share_notification", "跨设备通知", "将手机通知同步到同一小米账号的平板与电脑"),
        Triple("connection_service", "设备互联总开关", "HyperOS 跨设备发现与连接基础总控"),
        Triple("share_launcher", "妙享桌面", "允许在平板或电脑上打开手机应用窗口"),
        Triple("mirror_switch", "跨屏镜像", "允许在妙享桌面投屏控制手机画面"),
        Triple("share_clipboard", "跨设备剪贴板", "在同账号设备间自动同步复制的内容与图片"),
        Triple("share_camera", "跨设备相机", "将手机摄像头共享给平板或电脑使用"),
        Triple("relay_app", "应用接力", "在靠近的同账号设备上接续当前应用"),
        Triple("share_file", "跨设备文件", "允许快速互传或跨设备访问文件"),
        Triple("corp_network", "通信共享", "允许平板或电脑共享本机移动网络"),
        Triple("corp_network_auto_share", "通信共享自动连接", "靠近同账号设备时自动连接移动网络共享"),
        Triple("corp_phone", "通话共享", "允许在平板或电脑上接听和拨打手机来电"),
        Triple("connect_car", "车联互通", "允许连接支持 CarWith 的智能车机")
    )

    private val historyConfigPrefs by lazy {
        context.getSharedPreferences("mmf_ui_history_prefs", Context.MODE_PRIVATE)
    }

    private val historyArchive by lazy {
        NotifyHistoryArchiveStore(context)
    }

    fun getHistoryRetentionPolicy(): HistoryRetentionPolicy =
        HistoryRetentionPolicy.fromKey(historyConfigPrefs.getString(KEY_HISTORY_RETENTION, null))

    fun getHistorySettings(): Triple<Boolean, Boolean, Boolean> = Triple(
        historyConfigPrefs.getBoolean(KEY_HISTORY_ENABLED, true),
        historyConfigPrefs.getBoolean(KEY_HISTORY_HIDE_CONTENT, false),
        historyConfigPrefs.getBoolean(KEY_HISTORY_DEBUG_LOG, false)
    )

    suspend fun loadCachedNotifyHistory(): NotifyHistorySnapshot = withContext(Dispatchers.IO) {
        val prefs = historyConfigPrefs
        val policy = getHistoryRetentionPolicy()
        val entries = runCatching { historyArchive.queryEntries(policy) }.getOrDefault(emptyList())
        NotifyHistorySnapshot(
            loading = false,
            enabled = prefs.getBoolean(KEY_HISTORY_ENABLED, true),
            hideContent = prefs.getBoolean(KEY_HISTORY_HIDE_CONTENT, false),
            debugLog = prefs.getBoolean(KEY_HISTORY_DEBUG_LOG, false),
            retentionPolicy = policy,
            entries = entries
        )
    }

    suspend fun updateHistoryRetention(
        policy: HistoryRetentionPolicy,
        current: NotifyHistorySnapshot
    ): NotifyHistorySnapshot = withContext(Dispatchers.IO) {
        historyConfigPrefs.edit().putString(KEY_HISTORY_RETENTION, policy.key).apply()
        val entries = runCatching { historyArchive.pruneAndQuery(policy) }
            .getOrDefault(current.entries)
        current.copy(retentionPolicy = policy, entries = entries)
    }

    suspend fun callMilink(action: String, payload: JSONObject = JSONObject()): BridgeResult =
        callProviderList(BridgeProtocol.MILINK_AUTHORITIES, action, payload)

    suspend fun callMilinkNotif(action: String, payload: JSONObject = JSONObject()): BridgeResult =
        callProviderList(BridgeProtocol.MILINK_NOTIF_AUTHORITIES, action, payload)

    suspend fun fetchNativeNotifyState(): NativeNotifyState = withContext(Dispatchers.IO) {
        val res = callMilinkNotif("get_native_notify_state")
        if (!res.ok) {
            return@withContext NativeNotifyState(alive = false, error = res.error)
        }
        val d = res.data
        NativeNotifyState(
            alive = true,
            processName = d.optString("processName", ""),
            isTablet = d.optBoolean("isTablet", false),
            connectionServiceEnabled = d.optBoolean("connectionServiceEnabled", false),
            privacyEnabled = d.optBoolean("privacyEnabled", false),
            padReceiveRaw = d.optInt("padReceiveRaw", -1),
            padReceiveEnabled = d.optBoolean("padReceiveEnabled", false),
            miPhoneSendEnabled = d.optBoolean("miPhoneSendEnabled", false),
            discoveredDevices = parseNativeDevices(d.optJSONArray("discoveredDevices")),
            receiveSubscriptions = parseNativeSubscriptions(d.optJSONArray("receiveSubscriptions")),
            sendSubscriptions = parseNativeSubscriptions(d.optJSONArray("sendSubscriptions")),
            remoteAppLabels = parseStringMap(d.optJSONObject("remoteAppLabels")),
            remoteAppsCaches = parseRemoteAppsCaches(d.optJSONObject("remoteAppsCaches"))
        )
    }

    suspend fun fetchRemoteApps(deviceId: String, forceRefresh: Boolean = true): RemoteAppCatalogSnapshot =
        withContext(Dispatchers.IO) {
            val payload = JSONObject()
                .put("deviceId", deviceId)
                .put("forceRefresh", forceRefresh)
            val res = callMilinkNotif("fetch_remote_apps", payload)
            if (!res.ok) {
                return@withContext RemoteAppCatalogSnapshot(
                    loading = false,
                    source = "unavailable",
                    error = res.error
                )
            }
            val d = res.data
            val apps = parseInstalledAppInfoArray(d.optJSONArray("apps"))
            val ok = d.optBoolean("success", false)
            RemoteAppCatalogSnapshot(
                loading = false,
                source = d.optString("source", if (ok) "remote_live" else "unavailable"),
                stale = d.optBoolean("stale", false),
                updatedAt = d.optLong("updatedAt", 0L),
                apps = apps,
                error = if (ok) null else d.optString("message", "").ifBlank { null }
            )
        }

    private fun parseInstalledAppInfoArray(arr: JSONArray?): List<InstalledAppInfo> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = mutableListOf<InstalledAppInfo>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val pkg = obj.optString("packageName", "")
            if (pkg.isEmpty()) continue
            list.add(
                InstalledAppInfo(
                    packageName = pkg,
                    label = obj.optString("label", pkg).ifBlank { pkg },
                    isSystem = obj.optBoolean("isSystem", false)
                )
            )
        }
        return list
    }

    private fun parseStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.optString(k, "")
            if (k.isNotEmpty() && v.isNotEmpty()) {
                map[k] = v
            }
        }
        return map
    }

    private fun parseRemoteAppsCaches(obj: JSONObject?): Map<String, RemoteAppCatalogSnapshot> {
        if (obj == null) return emptyMap()
        val map = linkedMapOf<String, RemoteAppCatalogSnapshot>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val devId = keys.next()
            val entry = obj.optJSONObject(devId) ?: continue
            val apps = parseInstalledAppInfoArray(entry.optJSONArray("apps"))
            if (apps.isNotEmpty()) {
                map[devId] = RemoteAppCatalogSnapshot(
                    loading = false,
                    source = "remote_cache",
                    stale = true,
                    updatedAt = entry.optLong("updatedAt", 0L),
                    apps = apps
                )
            }
        }
        return map
    }

    private fun parseNativeDevices(arr: JSONArray?): List<NativeNotifyDeviceInfo> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = mutableListOf<NativeNotifyDeviceInfo>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("deviceId", "")
            if (id.isEmpty()) continue
            val nearbyOnline = if (obj.has("nearbyOnline")) {
                obj.optBoolean("nearbyOnline", false)
            } else {
                obj.optBoolean("isOnline", false)
            }
            val cloudOnline = obj.optBoolean("cloudOnline", false)
            val isOnline = obj.optBoolean("isOnline", nearbyOnline || cloudOnline)
            list.add(
                NativeNotifyDeviceInfo(
                    deviceId = id,
                    deviceName = obj.optString("deviceName", id),
                    deviceType = obj.optInt("deviceType", 0),
                    deviceTypeName = obj.optString("deviceTypeName", "设备"),
                    isOnline = isOnline,
                    nearbyOnline = nearbyOnline,
                    cloudOnline = cloudOnline,
                    subscribeStatus = obj.optInt("subscribeStatus", 0),
                    source = obj.optString("source", "")
                )
            )
        }
        return list.sortedWith(
            compareByDescending<NativeNotifyDeviceInfo> { it.nearbyOnline }
                .thenByDescending { it.cloudOnline }
                .thenBy { it.deviceName.lowercase() }
        )
    }

    private fun parseNativeSubscriptions(arr: JSONArray?): List<NativeSubscriptionEntry> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = mutableListOf<NativeSubscriptionEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("deviceId", "")
            if (id.isEmpty()) continue
            val appsArr = obj.optJSONArray("apps")
            val apps = mutableListOf<String>()
            if (appsArr != null) {
                for (j in 0 until appsArr.length()) {
                    val pkg = appsArr.optString(j, "")
                    if (pkg.isNotEmpty()) apps.add(pkg)
                }
            }
            list.add(
                NativeSubscriptionEntry(
                    deviceId = id,
                    deviceName = obj.optString("deviceName", id),
                    deviceType = obj.optInt("deviceType", 0),
                    deviceTypeName = obj.optString("deviceTypeName", "设备"),
                    deviceSwitch = obj.optInt("deviceSwitch", 1),
                    apps = apps
                )
            )
        }
        return list
    }

    suspend fun openFeatureNotificationPage(
        activity: Activity? = null,
        milinkScopeMissing: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        // 1. 由设备互联进程根据设备形态与“解锁平板原生跨设备通知”状态签发对应页面：
        //    手机 / 已解锁平板 -> FeatureNotificationActivity (收发双页)
        //    默认平板 / 国际版 -> GeneralActivity (extra_pref_key=text_pref_key_share_notification)
        val pi = fetchMilinkPendingIntent("get_feature_notify_pending_intent")
        if (pi != null && launchPendingIntent(pi, activity)) {
            return@withContext null
        }

        // 2. Bridge 未挂载时的降级方案
        if (launchCirculateFallback()) {
            return@withContext if (milinkScopeMissing) {
                "未在 LSPosed 勾选设备互联，无法直达系统「跨设备通知」设置，已为你打开小米互联主页"
            } else {
                "设备互联未连接，无法直达「跨设备通知」设置，已为你打开小米互联主页；请强行停止并重启「设备互联」"
            }
        }
        launchSystemSettingsFallback()
        "未找到跨设备通知页面，已打开系统设置，请确认设备互联已在 LSPosed 勾选生效"
    }

    suspend fun callVoiceAssist(action: String, payload: JSONObject = JSONObject()): BridgeResult =
        callProviderList(BridgeProtocol.VOICEASSIST_AUTHORITIES, action, payload)

    suspend fun callMirror(action: String, payload: JSONObject = JSONObject()): BridgeResult =
        callProviderList(BridgeProtocol.MIRROR_AUTHORITIES, action, payload)

    private val moduleLastUpdateTimeMs: Long by lazy {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        } catch (_: Throwable) {
            0L
        }
    }

    private fun isHostProcessStale(pingData: JSONObject): Boolean {
        if (!pingData.has("processStartTimeMs")) {
            return true
        }
        val startMs = pingData.optLong("processStartTimeMs", 0L)
        return startMs <= 0L || moduleLastUpdateTimeMs > startMs + 3_000L
    }

    suspend fun fetchMirrorStatus(): MirrorStatus = withContext(Dispatchers.IO) {
        val ping = callMirror("ping")
        if (!ping.ok) {
            return@withContext MirrorStatus(alive = false, error = ping.error)
        }
        MirrorStatus(
            alive = true,
            pid = ping.data.optInt("pid", 0),
            sdkInt = ping.data.optInt("sdkInt", 0),
            needsRestart = isHostProcessStale(ping.data)
        )
    }

    private suspend fun callProviderList(
        authorities: Array<String>,
        action: String,
        payload: JSONObject
    ): BridgeResult = withContext(Dispatchers.IO) {
        val extras = Bundle().apply {
            putString(BridgeProtocol.EXTRA_ACTION, action)
            putString(BridgeProtocol.EXTRA_PAYLOAD, payload.toString())
        }
        var lastError = "未连接到目标应用，请在 LSPosed 勾选对应作用域并重启该应用"
        for (auth in authorities) {
            try {
                val res = context.contentResolver.call(
                    Uri.parse("content://$auth"),
                    BridgeProtocol.CALL_METHOD_BRIDGE,
                    null,
                    extras
                )
                if (res != null && res.containsKey(BridgeProtocol.EXTRA_OK)) {
                    val ok = res.getBoolean(BridgeProtocol.EXTRA_OK, false)
                    return@withContext if (ok) {
                        val jsonStr = res.getString(BridgeProtocol.EXTRA_DATA, "{}")
                        BridgeResult(ok = true, data = JSONObject(jsonStr))
                    } else {
                        BridgeResult(
                            ok = false,
                            error = res.getString(BridgeProtocol.EXTRA_ERROR, "桥接调用失败")
                        )
                    }
                }
            } catch (t: Throwable) {
                lastError = "${t.javaClass.simpleName}: ${t.message}"
            }
        }
        BridgeResult(ok = false, error = lastError)
    }

    suspend fun fetchMilinkSnapshot(): MilinkStatusSnapshot = withContext(Dispatchers.IO) {
        val ping = callMilink("ping")
        if (!ping.ok) {
            return@withContext MilinkStatusSnapshot(alive = false, error = ping.error)
        }
        val pid = ping.data.optInt("pid", 0)
        val sdkInt = ping.data.optInt("sdkInt", 0)
        val stale = isHostProcessStale(ping.data)

        val settingsRes = callMilink("get_all_settings")
        if (!settingsRes.ok) {
            return@withContext MilinkStatusSnapshot(
                alive = true,
                pid = pid,
                sdkInt = sdkInt,
                error = settingsRes.error,
                needsRestart = stale
            )
        }
        val root = settingsRes.data
        val connJson = root.optJSONObject("connectivity") ?: JSONObject()
        val connectivityList = connectivityMeta.map { (key, title, desc) ->
            val obj = connJson.optJSONObject(key)
            val success = obj?.optBoolean("success", false) ?: false
            val nativeOnly = obj?.optBoolean("nativeOnly", false) ?: false
            val secureKey = obj?.optString("secureKey", "") ?: ""
            val rawMsg = obj?.optString("raw", "") ?: ""
            val secureVal = obj?.optInt("secureValue", -1) ?: -1
            val parsedVal = when {
                obj?.has("value") == true -> obj.optString("value").let { it == "true" || it == "1" }
                rawMsg.contains("\"value\":true") -> true
                rawMsg.contains("\"value\":false") -> false
                secureVal == 1 -> true
                else -> false
            }
            val category = when (key) {
                "share_notification", "connection_service" -> "核心状态"
                "share_launcher", "mirror_switch", "share_clipboard", "share_camera", "relay_app", "share_file" -> "跨端协同能力"
                "connect_car" -> "车联扩展"
                else -> "通信共享"
            }
            ConnectivitySwitchState(
                key = key,
                title = title,
                summary = desc,
                category = category,
                checked = parsedVal,
                supported = success || secureVal >= 0,
                handlerSupported = success,
                nativeOnly = nativeOnly,
                secureKey = secureKey,
                secureValue = secureVal,
                rawMessage = rawMsg
            )
        }

        val castJson = root.optJSONObject("cast") ?: JSONObject()
        val castList = listOf(
            "screen_projection" to ("电视投屏" to "查看或结束当前正在进行的电视投屏"),
            "private_projection" to ("隐私投屏" to "投屏时自动隐藏通知与来电悬浮弹窗")
        ).map { (k, meta) ->
            val obj = castJson.optJSONObject(k)
            val raw = obj?.optString("raw", "") ?: ""
            val active = obj?.optString("value")?.let { it == "true" || it == "1" }
                ?: raw.contains("\"value\":true")
            CastSettingState(k, meta.first, meta.second, active, raw)
        }

        val posObj = root.optJSONObject("desktopPosition")
        val posRaw = posObj?.optString("raw", "") ?: ""
        val posVal = when {
            posObj?.has("value") == true -> posObj.optString("value")
            posRaw.contains("left", ignoreCase = true) -> "left"
            posRaw.contains("right", ignoreCase = true) -> "right"
            else -> "unknown"
        }

        val deskDevicesRaw = root.optJSONObject("desktopDevices")?.optString("raw", "") ?: ""
        val desktopDeviceList = parseMilinkDeviceList(root.optJSONArray("desktopDeviceList"))
        val unlockRaw = root.optJSONObject("unlockDevices")?.optString("raw", "") ?: ""
        val unlockDeviceList = parseMilinkDeviceList(root.optJSONArray("unlockDeviceList"))
        val otherFeatureList = parseOtherFeatureDevices(root.optJSONArray("otherFeatureDevices"))

        MilinkStatusSnapshot(
            alive = true,
            pid = pid,
            sdkInt = sdkInt,
            connectivity = connectivityList,
            castSettings = castList,
            desktopPosition = posVal,
            desktopPositionSupported = posObj?.optBoolean("success", false) ?: false,
            desktopDevicesRaw = deskDevicesRaw,
            desktopDevices = desktopDeviceList,
            unlockDevicesRaw = unlockRaw,
            unlockDevices = unlockDeviceList,
            otherFeatureDevices = otherFeatureList,
            lyraUserSetCrossNotify = root.optInt("lyraUserSetCrossNotify", -1),
            needsRestart = stale
        )
    }

    private fun parseOtherFeatureDevices(arr: JSONArray?): List<MilinkFeatureDeviceEntry> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = mutableListOf<MilinkFeatureDeviceEntry>()
        for (i in 0 until arr.length()) {
            val group = arr.optJSONObject(i) ?: continue
            val feature = group.optString("feature", "").trim()
            if (feature.isEmpty()) continue
            val label = connectivityMeta.find { it.first == feature }?.second
                ?: milinkFeatureLabel(feature)
            val devices = parseMilinkDeviceList(group.optJSONArray("devices"))
            devices.forEach { dev ->
                list.add(MilinkFeatureDeviceEntry(feature = feature, featureLabel = label, device = dev))
            }
        }
        return list
    }

    private fun parseMilinkDeviceList(arr: JSONArray?): List<MilinkDeviceEntry> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = mutableListOf<MilinkDeviceEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("deviceId", "")
            if (id.isEmpty()) continue
            list.add(
                MilinkDeviceEntry(
                    deviceId = id,
                    deviceName = obj.optString("deviceName", id),
                    deviceType = obj.optInt("deviceType", 0),
                    deviceTypeName = obj.optString("deviceTypeName", "设备"),
                    status = obj.optInt("status", 0),
                    enabled = obj.optBoolean("enabled", false),
                    synergyActive = obj.optBoolean("synergyActive", false),
                    lastUsedTime = obj.optLong("lastUsedTime", 0L),
                    extra = obj.optString("extra", "")
                )
            )
        }
        return list.sortedWith(
            compareByDescending<MilinkDeviceEntry> { it.synergyActive }
                .thenByDescending { it.enabled }
                .thenByDescending { it.lastUsedTime }
        )
    }

    suspend fun fetchVoiceAssistState(
        forceDeviceRefresh: Boolean = false
    ): Pair<VoiceAssistStatus, Pair<List<RemoteDeviceInfo>, List<ForwardRuleInfo>>> =
        withContext(Dispatchers.IO) {
            val ping = callVoiceAssist("ping")
            if (!ping.ok) {
                return@withContext Triple(
                    VoiceAssistStatus(alive = false, error = ping.error),
                    emptyList<RemoteDeviceInfo>(),
                    emptyList<ForwardRuleInfo>()
                ).let { it.first to (it.second to it.third) }
            }
            val d = ping.data
            val status = VoiceAssistStatus(
                alive = true,
                pid = d.optInt("pid", 0),
                hasStore = d.optBoolean("hasStore", false),
                hasPermissionStore = d.optBoolean("hasPermissionStore", false),
                hasDeviceService = d.optBoolean("hasDeviceService", false),
                hasManageTool = d.optBoolean("hasManageTool", false),
                hasListener = d.optBoolean("hasListener", false),
                nlsGranted = d.optBoolean("nlsGranted", false),
                localDeviceId = d.optString("localDeviceId", ""),
                localDeviceName = d.optString("localDeviceName", ""),
                needsRestart = isHostProcessStale(d)
            )

            val devices = mutableListOf<RemoteDeviceInfo>()
            val devPayload = JSONObject().put("forceRefresh", forceDeviceRefresh)
            val devRes = callVoiceAssist("list_devices", devPayload)
            if (devRes.ok) {
                val arr = devRes.data.optJSONArray("devices") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    devices.add(
                        RemoteDeviceInfo(
                            deviceId = obj.optString("deviceId"),
                            name = obj.optString("name"),
                            source = obj.optString("source"),
                            continuityId = obj.optString("continuityId"),
                            isCurrentDevice = obj.optBoolean("isCurrentDevice", false),
                            isOnline = obj.optBoolean("isOnline", false),
                            mitalkOnline = obj.optBoolean("mitalkOnline", false),
                            continuityReachable = obj.optBoolean("continuityReachable", false),
                            permissionGranted = obj.optBoolean("permissionGranted", false)
                        )
                    )
                }
            }

            val rules = mutableListOf<ForwardRuleInfo>()
            val blockedIncoming = mutableListOf<String>()
            val recentIncoming = mutableListOf<RecentIncomingAppInfo>()
            val ruleRes = callVoiceAssist("list_rules")
            if (ruleRes.ok) {
                val arr = ruleRes.data.optJSONArray("rules") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    val src = r.optJSONObject("source")
                    val dst = r.optJSONObject("target")
                    val flt = r.optJSONObject("filter")
                    val gArr = flt?.optJSONArray("andGroups") ?: JSONArray()
                    val groups = mutableListOf<AndGroupModel>()
                    for (gi in 0 until gArr.length()) {
                        val gObj = gArr.optJSONObject(gi) ?: continue
                        val bArr = gObj.optJSONArray("branches") ?: JSONArray()
                        val branches = mutableListOf<List<ConditionModel>>()
                        for (bi in 0 until bArr.length()) {
                            val cArr = bArr.optJSONArray(bi) ?: continue
                            val conds = mutableListOf<ConditionModel>()
                            for (ci in 0 until cArr.length()) {
                                val cObj = cArr.optJSONObject(ci) ?: continue
                                conds.add(
                                    ConditionModel(
                                        field = cObj.optString("field"),
                                        op = cObj.optString("op"),
                                        value = cObj.optString("value")
                                    )
                                )
                            }
                            if (conds.isNotEmpty()) branches.add(conds)
                        }
                        if (branches.isNotEmpty()) groups.add(AndGroupModel(branches))
                    }
                    rules.add(
                        ForwardRuleInfo(
                            ruleId = r.optString("ruleId"),
                            status = r.optString("status", "active"),
                            paused = r.optBoolean("paused", false),
                            sourceId = src?.optString("deviceId", "") ?: "",
                            sourceName = src?.optString("deviceName", "") ?: "",
                            targetId = dst?.optString("deviceId", "") ?: "",
                            targetName = dst?.optString("deviceName", "") ?: "",
                            ruleText = flt?.optString("ruleText", "") ?: "",
                            andGroups = groups
                        )
                    )
                }

                val blockedArr = ruleRes.data.optJSONArray("blockedIncomingPackages") ?: JSONArray()
                for (i in 0 until blockedArr.length()) {
                    val pkg = blockedArr.optString(i, "").trim()
                    if (pkg.isNotEmpty()) blockedIncoming.add(pkg)
                }

                val recentArr = ruleRes.data.optJSONArray("recentIncomingApps") ?: JSONArray()
                for (i in 0 until recentArr.length()) {
                    val obj = recentArr.optJSONObject(i) ?: continue
                    val pkg = obj.optString("packageName", "").trim()
                    if (pkg.isEmpty()) continue
                    recentIncoming.add(
                        RecentIncomingAppInfo(
                            packageName = pkg,
                            appName = obj.optString("appName", "").trim(),
                            lastSeenMs = obj.optLong("lastSeenMs", 0L)
                        )
                    )
                }
            }
            val finalStatus = status.copy(
                blockedIncomingPackages = blockedIncoming,
                recentIncomingApps = recentIncoming
            )
            finalStatus to (devices to rules)
        }

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val list = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        list.asSequence()
            .filter { it.packageName !in PresetAppCatalog.blockedPackages }
            .distinctBy { it.packageName }
            .filter { app ->
                val isSys = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSys = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                !isSys || isUpdatedSys || PresetAppCatalog.isPresetApp(app.packageName) ||
                    pm.getLaunchIntentForPackage(app.packageName) != null
            }
            .map {
                val label = try {
                    it.loadLabel(pm).toString()
                } catch (_: Throwable) {
                    it.packageName
                }
                val isSys = (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                InstalledAppInfo(it.packageName, label, isSys)
            }
            .sortedWith(
                compareByDescending<InstalledAppInfo> {
                    PresetAppCatalog.isPresetApp(it.packageName)
                }.thenBy { it.isSystem }.thenBy { it.label.lowercase() }
            )
            .toList()
    }

    fun isPackageInstalled(pkg: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun isLauncherIconVisible(): Boolean {
        val state = context.packageManager.getComponentEnabledSetting(
            ComponentName(context.packageName, BridgeProtocol.LAUNCHER_ALIAS_CLASS)
        )
        return state != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    fun setLauncherIconVisible(visible: Boolean) {
        val newState = if (visible) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context.packageName, BridgeProtocol.LAUNCHER_ALIAS_CLASS),
            newState,
            PackageManager.DONT_KILL_APP
        )
    }

    fun openSystemNotificationListenerSettings() {
        try {
            val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    suspend fun openMilinkSettingsPage(
        activity: Activity? = null,
        milinkScopeMissing: Boolean = false
    ): String? = withContext(Dispatchers.IO) {
        // 1. 通过已挂载的 com.milink.service 签发 PendingIntent，合法绕过 miui.permission.USE_INTERNAL_GENERAL_API 限制直达 ConnectivityActivity
        val pi = fetchMilinkPendingIntent("get_settings_pending_intent")
        if (pi != null && launchPendingIntent(pi, activity)) {
            return@withContext null
        }

        // 2. Bridge 未挂载时的降级方案：打开无权限限制的设备互联主页 (CirculateWorldActivity)
        if (launchCirculateFallback()) {
            return@withContext if (milinkScopeMissing) {
                "未在 LSPosed 勾选设备互联，已为你打开小米互联主页；如需直达系统设置页，请在 LSPosed 勾选设备互联后重启"
            } else {
                "设备互联未连接，已为你打开小米互联主页；如需直达系统设置页，请强行停止并重启「设备互联」"
            }
        }

        // 3. 兜底跳转系统设置主页
        launchSystemSettingsFallback()
        "未找到设备互联页面，已打开系统设置，请进入「更多连接 > 设备互联」"
    }

    private suspend fun launchCirculateFallback(): Boolean = withContext(Dispatchers.Main) {
        try {
            val intent = Intent().apply {
                setClassName(
                    BridgeProtocol.MILINK_PACKAGE,
                    "com.miui.circulate.world.CirculateWorldActivity"
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun launchSystemSettingsFallback() = withContext(Dispatchers.Main) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
        }
    }

    private suspend fun launchPendingIntent(pi: PendingIntent, activity: Activity?): Boolean {
        val optionsBundle = if (Build.VERSION.SDK_INT >= 34) {
            val mode = if (Build.VERSION.SDK_INT >= 36) {
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
            } else {
                @Suppress("DEPRECATION")
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            }
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(mode)
                .toBundle()
        } else {
            null
        }
        return withContext(Dispatchers.Main) {
            try {
                if (activity != null && !activity.isFinishing) {
                    activity.startIntentSender(
                        pi.intentSender,
                        null,
                        0,
                        0,
                        0,
                        optionsBundle
                    )
                } else if (Build.VERSION.SDK_INT >= 34 && optionsBundle != null) {
                    pi.send(optionsBundle)
                } else {
                    pi.send()
                }
                true
            } catch (_: Throwable) {
                try {
                    if (Build.VERSION.SDK_INT >= 34 && optionsBundle != null) {
                        pi.send(optionsBundle)
                    } else {
                        pi.send()
                    }
                    true
                } catch (_: Throwable) {
                    false
                }
            }
        }
    }

    private fun fetchMilinkPendingIntent(action: String): PendingIntent? {
        val extras = Bundle().apply {
            putString(BridgeProtocol.EXTRA_ACTION, action)
            putString(BridgeProtocol.EXTRA_PAYLOAD, "{}")
        }
        for (auth in BridgeProtocol.MILINK_AUTHORITIES) {
            try {
                val res = context.contentResolver.call(
                    Uri.parse("content://$auth"),
                    BridgeProtocol.CALL_METHOD_BRIDGE,
                    null,
                    extras
                )
                if (res != null && res.getBoolean(BridgeProtocol.EXTRA_OK, false)) {
                    val pi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        res.getParcelable("pendingIntent", PendingIntent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        res.getParcelable("pendingIntent") as? PendingIntent
                    }
                    if (pi != null) return pi
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    fun openAppDetailsSettings(pkg: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    fun getModuleVersionLabel(): String {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            "v${info.versionName ?: "2.0"} ($code)"
        } catch (_: Throwable) {
            "v2.0"
        }
    }

    suspend fun fetchNotifyHistory(): NotifyHistorySnapshot = withContext(Dispatchers.IO) {
        coroutineScope {
            val vaDeferred = async { callVoiceAssist("list_history") }
            val milinkDeferred = async { callMilinkNotif("get_native_history") }
            val vaRes = vaDeferred.await()
            val milinkRes = milinkDeferred.await()

            val prefs = historyConfigPrefs
            val vaClearedAtMs = prefs.getLong(KEY_VA_CLEARED_AT_MS, 0L)
            val milinkClearedAtMs = prefs.getLong(KEY_MILINK_CLEARED_AT_MS, 0L)
            val policy = getHistoryRetentionPolicy()

            val entries = mutableListOf<NotifyHistoryEntry>()
            if (vaRes.ok) {
                entries += parseHistoryArray(vaRes.data.optJSONArray("entries"), defaultChannel = "voiceassist")
                    .filter { maxOf(it.timestampMs, it.lastTimestampMs) > vaClearedAtMs }
            }
            if (milinkRes.ok) {
                entries += parseHistoryArray(milinkRes.data.optJSONArray("entries"), defaultChannel = "milink")
                    .filter { maxOf(it.timestampMs, it.lastTimestampMs) > milinkClearedAtMs }
            }

            val enabled: Boolean
            val hideContent: Boolean
            val debugLog: Boolean
            if (prefs.contains(KEY_HISTORY_ENABLED)) {
                enabled = prefs.getBoolean(KEY_HISTORY_ENABLED, true)
                hideContent = prefs.getBoolean(KEY_HISTORY_HIDE_CONTENT, false)
            } else {
                enabled = when {
                    vaRes.ok -> vaRes.data.optBoolean("enabled", true)
                    milinkRes.ok -> milinkRes.data.optBoolean("enabled", true)
                    else -> true
                }
                hideContent = when {
                    vaRes.ok -> vaRes.data.optBoolean("hideContent", false)
                    milinkRes.ok -> milinkRes.data.optBoolean("hideContent", false)
                    else -> false
                }
                prefs.edit()
                    .putBoolean(KEY_HISTORY_ENABLED, enabled)
                    .putBoolean(KEY_HISTORY_HIDE_CONTENT, hideContent)
                    .apply()
            }
            if (prefs.contains(KEY_HISTORY_DEBUG_LOG)) {
                debugLog = prefs.getBoolean(KEY_HISTORY_DEBUG_LOG, false)
            } else {
                debugLog = when {
                    vaRes.ok -> vaRes.data.optBoolean("debugLog", false)
                    milinkRes.ok -> milinkRes.data.optBoolean("debugLog", false)
                    else -> false
                }
                prefs.edit().putBoolean(KEY_HISTORY_DEBUG_LOG, debugLog).apply()
            }

            // 以界面进程保存的配置为准，把未同步的宿主拉回一致状态，避免重启/重装后配置漂移。
            val syncPayload = JSONObject().apply {
                put("enabled", enabled)
                put("hideContent", hideContent)
                put("debugLog", debugLog)
            }
            if (vaRes.ok && (vaRes.data.optBoolean("enabled", true) != enabled ||
                        vaRes.data.optBoolean("hideContent", false) != hideContent ||
                        vaRes.data.optBoolean("debugLog", false) != debugLog)) {
                callVoiceAssist("set_history_config", syncPayload)
            }
            if (milinkRes.ok && (milinkRes.data.optBoolean("enabled", true) != enabled ||
                        milinkRes.data.optBoolean("hideContent", false) != hideContent ||
                        milinkRes.data.optBoolean("debugLog", false) != debugLog)) {
                callMilinkNotif("set_native_history_config", syncPayload)
            }

            val archivedEntries = runCatching { historyArchive.upsertAndQuery(entries, policy) }
                .getOrElse { entries.sortedByDescending { maxOf(it.timestampMs, it.lastTimestampMs) } }

            NotifyHistorySnapshot(
                loading = false,
                enabled = enabled,
                hideContent = hideContent,
                debugLog = debugLog,
                retentionPolicy = policy,
                entries = archivedEntries,
                vaAlive = vaRes.ok,
                vaError = if (vaRes.ok) null else vaRes.error,
                milinkAlive = milinkRes.ok,
                milinkError = if (milinkRes.ok) null else milinkRes.error
            )
        }
    }

    suspend fun clearNotifyHistory(channel: String? = null): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val clearNowMs = System.currentTimeMillis()
        historyConfigPrefs.edit().apply {
            if (channel == null || channel == "voiceassist") putLong(KEY_VA_CLEARED_AT_MS, clearNowMs)
            if (channel == null || channel == "milink") putLong(KEY_MILINK_CLEARED_AT_MS, clearNowMs)
        }.apply()
        val localCleared = historyArchive.clear(channel)

        coroutineScope {
            val vaJob = if (channel == null || channel == "voiceassist") {
                async { callVoiceAssist("clear_history") }
            } else null
            val milinkJob = if (channel == null || channel == "milink") {
                async { callMilinkNotif("clear_native_history") }
            } else null

            val vaRes = vaJob?.await()
            val milinkRes = milinkJob?.await()
            val anyOk = (vaRes?.ok == true) || (milinkRes?.ok == true) || localCleared
            val err = listOfNotNull(
                vaRes?.takeIf { !it.ok }?.let { "超级小爱: ${it.error}" },
                milinkRes?.takeIf { !it.ok }?.let { "设备互联: ${it.error}" }
            ).joinToString("；")
            anyOk to err
        }
    }

    suspend fun deleteNotifyHistoryEntry(channel: String, entryId: String): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val localDeleted = historyArchive.deleteEntry(channel, entryId)
            val payload = JSONObject().put("id", entryId)
            val hostRes = when (channel) {
                "voiceassist" -> callVoiceAssist("delete_history_entry", payload)
                "milink" -> callMilinkNotif("delete_native_history_entry", payload)
                else -> BridgeResult(ok = true)
            }
            (localDeleted || hostRes.ok) to (if (hostRes.ok) "" else hostRes.error)
        }

    suspend fun setHistoryConfig(
        enabled: Boolean?,
        hideContent: Boolean?,
        debugLog: Boolean? = null
    ): Pair<Boolean, String> =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                if (enabled != null) put("enabled", enabled)
                if (hideContent != null) put("hideContent", hideContent)
                if (debugLog != null) put("debugLog", debugLog)
            }
            historyConfigPrefs.edit().apply {
                if (enabled != null) putBoolean(KEY_HISTORY_ENABLED, enabled)
                if (hideContent != null) putBoolean(KEY_HISTORY_HIDE_CONTENT, hideContent)
                if (debugLog != null) putBoolean(KEY_HISTORY_DEBUG_LOG, debugLog)
            }.apply()
            coroutineScope {
                val vaDeferred = async { callVoiceAssist("set_history_config", payload) }
                val milinkDeferred = async { callMilinkNotif("set_native_history_config", payload) }
                val vaRes = vaDeferred.await()
                val milinkRes = milinkDeferred.await()
                val anyOk = vaRes.ok || milinkRes.ok
                val err = listOfNotNull(
                    vaRes.takeIf { !it.ok }?.let { "超级小爱: ${it.error}" },
                    milinkRes.takeIf { !it.ok }?.let { "设备互联: ${it.error}" }
                ).joinToString("；")
                anyOk to err
            }
        }

    suspend fun fetchHistoryIcons(packages: List<String>): Map<String, String> = withContext(Dispatchers.IO) {
        val clean = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return@withContext emptyMap()
        val result = linkedMapOf<String, String>()
        val payload = JSONObject().put("packages", JSONArray(clean))
        val vaRes = callVoiceAssist("get_history_icons", payload)
        if (vaRes.ok) {
            val iconsObj = vaRes.data.optJSONObject("icons")
            if (iconsObj != null) {
                val keys = iconsObj.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next()
                    val b64 = iconsObj.optString(pkg, "")
                    if (b64.isNotEmpty()) result[pkg] = b64
                }
            }
        }
        val remaining = clean.filter { !result.containsKey(it) }
        if (remaining.isNotEmpty()) {
            val milinkRes = callMilinkNotif(
                "get_native_history_icons",
                JSONObject().put("packages", JSONArray(remaining))
            )
            if (milinkRes.ok) {
                val iconsObj = milinkRes.data.optJSONObject("icons")
                if (iconsObj != null) {
                    val keys = iconsObj.keys()
                    while (keys.hasNext()) {
                        val pkg = keys.next()
                        val b64 = iconsObj.optString(pkg, "")
                        if (b64.isNotEmpty() && !result.containsKey(pkg)) result[pkg] = b64
                    }
                }
            }
        }
        result
    }

    private fun parseHistoryArray(arr: JSONArray?, defaultChannel: String): List<NotifyHistoryEntry> {
        if (arr == null || arr.length() == 0) return emptyList()
        val list = ArrayList<NotifyHistoryEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            list.add(
                NotifyHistoryEntry(
                    id = obj.optString("id", "${defaultChannel}_$i"),
                    timestampMs = obj.optLong("timestampMs", 0L),
                    channel = obj.optString("channel", defaultChannel).ifBlank { defaultChannel },
                    direction = obj.optString("direction", "outgoing"),
                    packageName = obj.optString("packageName", ""),
                    appName = obj.optString("appName", ""),
                    peerId = obj.optString("peerId", ""),
                    peerName = obj.optString("peerName", ""),
                    title = obj.optString("title", ""),
                    content = obj.optString("content", ""),
                    transport = obj.optString("transport", ""),
                    status = obj.optString("status", ""),
                    reason = obj.optString("reason", ""),
                    extra = obj.optString("extra", ""),
                    debugInfo = obj.optString("debugInfo", ""),
                    repeatCount = obj.optInt("repeatCount", 1).coerceAtLeast(1),
                    lastTimestampMs = obj.optLong("lastTimestampMs", 0L)
                )
            )
        }
        return list
    }
}
