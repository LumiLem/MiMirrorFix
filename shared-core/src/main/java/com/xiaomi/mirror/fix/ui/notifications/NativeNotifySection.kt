package com.xiaomi.mirror.fix.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.ConnectivitySwitchState
import com.xiaomi.mirror.fix.ui.NativeNotifyDeviceInfo
import com.xiaomi.mirror.fix.ui.NativeNotifyState
import com.xiaomi.mirror.fix.ui.NativeSubscriptionEntry
import com.xiaomi.mirror.fix.ui.nativePresetAppPackages
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.DeviceListItemRow
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun LazyListScope.nativeNotifyCoreItems(
    isTablet: Boolean,
    nativeNotifyState: NativeNotifyState,
    milinkNeedsRestart: Boolean = false,
    milinkScopeMissing: Boolean,
    mirrorInstalled: Boolean,
    mirrorAlive: Boolean,
    mirrorScopeMissingForPad: Boolean,
    legacyNotifySwitch: ConnectivitySwitchState?,
    unlockPadNativeNotify: Boolean,
    nativeBypassLockScreen: Boolean,
    nativeAllApps: Boolean,
    nativeBidirectional: Boolean,
    onToggleUnlockPadNativeNotify: (Boolean) -> Unit,
    onToggleNativeBypassLockScreen: (Boolean) -> Unit,
    onToggleNativeAllApps: (Boolean) -> Unit,
    onToggleNativeBidirectional: (Boolean) -> Unit,
    onToggleLegacyShareNotification: (Boolean) -> Unit,
    onRequestMilinkScope: () -> Unit,
    onRequestMirrorScope: () -> Unit,
    onOpenNativeNotificationSettings: () -> Unit,
    onOpenMilinkAppDetails: () -> Unit = {}
) {
    item(key = "native_core_title") { SmallTitle(text = "小米原生通知", modifier = Modifier.animateItem()) }

    item(key = "native_core_card") {
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val nativeBridgeTitle = when {
                nativeNotifyState.alive && milinkNeedsRestart -> "原生通知需要重启"
                nativeNotifyState.alive -> "原生通知已就绪"
                milinkScopeMissing -> "原生通知未启用"
                else -> "原生通知未连接"
            }
            val nativeBridgeSummary = if (nativeNotifyState.alive) {
                when {
                    milinkNeedsRestart ->
                        "模块刚更新，点击前往重启「设备互联」后生效"
                    !nativeNotifyState.connectionServiceEnabled ->
                        "设备互联总开关未开，暂无法同步"
                    !nativeNotifyState.privacyEnabled ->
                        "跨设备隐私授权未开，暂无法同步"
                    legacyNotifySwitch != null && !legacyNotifySwitch.checked ->
                        "系统跨设备通知总开关已关闭"
                    isTablet && !nativeNotifyState.padReceiveEnabled ->
                        "平板通知接收已暂停"
                    else ->
                        "状态正常 · ${if (isTablet) "平板端" else "手机端"}"
                }
            } else if (milinkScopeMissing) {
                "未在 LSPosed 勾选设备互联，点击一键申请作用域"
            } else {
                nativeNotifyState.error ?: "请在 LSPosed 勾选设备互联并重启该应用"
            }
            val nativeBridgeClick: (() -> Unit)? = when {
                nativeNotifyState.alive && milinkNeedsRestart -> onOpenMilinkAppDetails
                milinkScopeMissing && !nativeNotifyState.alive -> onRequestMilinkScope
                else -> null
            }

            BasicComponent(
                title = nativeBridgeTitle,
                summary = nativeBridgeSummary,
                onClick = nativeBridgeClick
            )

            if (isTablet) {
                SwitchPreference(
                    title = "解锁平板原生跨设备通知",
                    summary = when {
                        unlockPadNativeNotify && mirrorScopeMissingForPad ->
                            "已解锁原生通知与订阅；点击通知调起镜像还需申请「跨屏协同」作用域"
                        unlockPadNativeNotify && mirrorInstalled && !mirrorAlive ->
                            "已解锁原生通知；重启「跨屏协同」后支持点击通知调起手机镜像"
                        unlockPadNativeNotify ->
                            "已解锁平板原生通知、设备搜索订阅，并支持点击通知调起手机镜像"
                        mirrorScopeMissingForPad ->
                            "默认关闭；开启后将同时申请「跨屏协同」作用域以支持点击通知调起镜像"
                        else ->
                            "默认关闭；开启后可解锁平板原生设置与订阅，并支持点击通知调起手机镜像"
                    },
                    checked = unlockPadNativeNotify,
                    onCheckedChange = onToggleUnlockPadNativeNotify
                )
                if (unlockPadNativeNotify && mirrorScopeMissingForPad) {
                    ArrowPreference(
                        title = "申请「跨屏协同」作用域",
                        summary = "授权后在平板点击跨设备通知即可直接拉起手机镜像小窗",
                        onClick = onRequestMirrorScope
                    )
                }
            }

            SwitchPreference(
                title = if (isTablet) "允许平板与手机双向同步" else "允许发现并连接平板设备",
                summary = if (isTablet) {
                    if (nativeBidirectional) {
                        "允许平板反向推送通知给手机"
                    } else {
                        "当前仅允许接收来自手机的通知"
                    }
                } else {
                    if (nativeBidirectional) {
                        "允许手机与平板互传通知（系统原生仅限手机之间）"
                    } else {
                        "保持系统默认，仅在手机之间同步"
                    }
                },
                checked = nativeBidirectional,
                onCheckedChange = onToggleNativeBidirectional
            )

            SwitchPreference(
                title = "支持全部第三方应用",
                summary = if (nativeAllApps) {
                    "可同步任意应用通知（三方应用需附近直连，预设应用支持云端）"
                } else {
                    "仅限微信、QQ、飞书、钉钉、企微、短信"
                },
                checked = nativeAllApps,
                onCheckedChange = onToggleNativeAllApps
            )

            SwitchPreference(
                title = "亮屏解锁时也同步发送",
                summary = if (nativeBypassLockScreen) {
                    "手机亮屏使用时也会同步发送通知"
                } else {
                    "仅息屏或锁屏时发送（系统默认策略）"
                },
                checked = nativeBypassLockScreen,
                onCheckedChange = onToggleNativeBypassLockScreen
            )

            if (legacyNotifySwitch != null) {
                SwitchPreference(
                    title = "系统跨设备通知总开关",
                    summary = "控制跨设备通知总开关（当前${if (legacyNotifySwitch.checked) "已开启" else "已关闭"}）",
                    checked = legacyNotifySwitch.checked,
                    onCheckedChange = onToggleLegacyShareNotification
                )
            }

            val openSettingsSummary = when {
                milinkScopeMissing && !nativeNotifyState.alive ->
                    "未勾选设备互联作用域，点击后将降级打开小米互联主页"
                isTablet && unlockPadNativeNotify ->
                    "前往系统「跨设备通知」双标签收发页（已与手机端保持一致）"
                isTablet ->
                    "前往平板系统「跨设备通知」通用页（开启上方解锁可切为收发双页）"
                else ->
                    "前往系统「跨设备通知」双标签收发页，管理设备互传与 iPhone 同步"
            }
            ArrowPreference(
                title = "打开系统「跨设备通知」设置",
                summary = openSettingsSummary,
                onClick = onOpenNativeNotificationSettings
            )
        }
    }
}

internal fun LazyListScope.nativeNotifyDeviceItems(
    isTablet: Boolean,
    nativeNotifyState: NativeNotifyState,
    mergedNativeDevices: List<NativeNotifyDeviceInfo>,
    nativeReceiveSubMap: Map<String, NativeSubscriptionEntry>,
    appLabelMap: Map<String, String>,
    nativeBidirectional: Boolean,
    onTogglePadReceiveState: (Boolean) -> Unit,
    onStartNativeDiscovery: () -> Unit,
    onShowManualNativeDialog: () -> Unit,
    onEditNativeTarget: (Pair<String, String>) -> Unit,
    onEditSendTarget: (NativeSubscriptionEntry) -> Unit
) {
    item(key = "native_receive_title") { SmallTitle(text = "接收其他设备的通知", modifier = Modifier.animateItem()) }

    item(key = "native_receive_card") {
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (isTablet) {
                SwitchPreference(
                    title = "平板通知接收",
                    summary = if (nativeNotifyState.padReceiveEnabled) {
                        "接收附近同账号设备推送的通知（点击可开小窗）"
                    } else {
                        "已暂停在本平板显示跨设备通知"
                    },
                    checked = nativeNotifyState.padReceiveEnabled,
                    onCheckedChange = onTogglePadReceiveState
                )
            } else {
                BasicComponent(
                    title = "手机接收说明",
                    summary = if (nativeBidirectional) {
                        "已开启跨设备兼容，可在下方扫描并订阅手机或平板通知"
                    } else {
                        "默认接收其他手机通知；如需接收平板，请在上方开启「允许发现并连接平板设备」"
                    }
                )
            }

            if (mergedNativeDevices.isEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "暂未发现附近同账号设备。请确认两台设备登录同一小米账号、已开启蓝牙和同一 Wi-Fi，并打开设备互联开关。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            text = "扫描附近设备",
                            onClick = onStartNativeDiscovery,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "手动添加设备",
                            onClick = onShowManualNativeDialog,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                mergedNativeDevices.forEachIndexed { idx, dev ->
                    val sub = nativeReceiveSubMap[dev.deviceId]
                    val subApps = sub?.apps.orEmpty()
                    val subCount = subApps.size
                    val reachability = resolveNativeDeviceReachability(dev, subApps)
                    val badges = buildList {
                        add(dev.deviceTypeName to BadgeTone.PRIMARY)
                        add(reachability.label to reachability.tone)
                        add(
                            when {
                                subCount <= 0 -> "未订阅" to BadgeTone.WARNING
                                sub?.deviceSwitch == 0 -> "已暂停 $subCount 个" to BadgeTone.NEUTRAL
                                else -> "已订阅 $subCount 个" to BadgeTone.SUCCESS
                            }
                        )
                    }
                    val previewApps = subApps.take(4)
                        .joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                    val subtitle = buildString {
                        if (subCount > 0) {
                            append("已订阅: $previewApps${if (subCount > 4) " 等${subCount}个" else ""}")
                        } else {
                            append("ID: ${dev.deviceId}")
                        }
                        if (!reachability.note.isNullOrBlank()) {
                            append("\n${reachability.note}")
                        } else if (subCount > 0) {
                            append("\n点击管理订阅应用")
                        } else {
                            append("\n点击选择要接收的应用")
                        }
                    }
                    DeviceListItemRow(
                        title = dev.deviceName.ifBlank { dev.deviceId },
                        badges = badges,
                        subtitle = subtitle,
                        onClick = {
                            onEditNativeTarget(dev.deviceId to dev.deviceName.ifBlank { dev.deviceId })
                        }
                    )
                    if (idx < mergedNativeDevices.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "重新扫描附近设备",
                    summary = "搜索附近同一小米账号设备并刷新列表",
                    onClick = onStartNativeDiscovery
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "手动添加设备 ID",
                    summary = "直接输入设备 ID 添加订阅",
                    onClick = onShowManualNativeDialog
                )
            }
        }
    }

    item(key = "native_send_title") { SmallTitle(text = "向其他设备发送通知", modifier = Modifier.animateItem()) }

    item(key = "native_send_card") {
        Card(
            modifier = Modifier
                .animateItem()
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (isTablet && !nativeBidirectional) {
                BasicComponent(
                    title = "平板发送说明",
                    summary = "如需向手机发送本平板通知，请先开启上方的「允许平板与手机双向同步」"
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }

            if (nativeNotifyState.sendSubscriptions.isEmpty()) {
                BasicComponent(
                    title = "暂无设备订阅本机",
                    summary = "在其他设备的「跨设备通知」页面中扫描并选择本机即可开始同步"
                )
            } else {
                nativeNotifyState.sendSubscriptions.forEachIndexed { idx, entry ->
                    val peerDev = mergedNativeDevices.find { it.deviceId == entry.deviceId }
                    val reachability = resolveNativeDeviceReachability(peerDev, entry.apps)
                    val previewApps = entry.apps.take(4)
                        .joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                    val subtitle = buildString {
                        append("已订阅 ${entry.apps.size} 个应用")
                        if (previewApps.isNotBlank()) {
                            append(": $previewApps")
                        }
                        if (entry.apps.size > 4) {
                            append(" 等")
                        }
                        append("\n")
                        append(reachability.note ?: "点击管理或暂停发送")
                    }
                    DeviceListItemRow(
                        title = "发送至 ${entry.deviceName.ifBlank { entry.deviceId }} (${entry.deviceTypeName})",
                        badges = listOf(
                            (if (entry.deviceSwitch == 1) "正在发送" else "已暂停") to
                                (if (entry.deviceSwitch == 1) BadgeTone.SUCCESS else BadgeTone.NEUTRAL),
                            reachability.label to reachability.tone
                        ),
                        subtitle = subtitle,
                        onClick = { onEditSendTarget(entry) }
                    )
                    if (idx < nativeNotifyState.sendSubscriptions.lastIndex) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}

private data class NativeDeviceReachability(
    val label: String,
    val tone: BadgeTone,
    val note: String? = null
)

private fun resolveNativeDeviceReachability(
    device: NativeNotifyDeviceInfo?,
    subscribedApps: List<String>
): NativeDeviceReachability {
    if (device == null || (!device.nearbyOnline && !device.cloudOnline)) {
        return NativeDeviceReachability("离线", BadgeTone.NEUTRAL)
    }
    if (device.nearbyOnline) {
        return NativeDeviceReachability("附近直连", BadgeTone.SUCCESS)
    }
    val hasThirdParty = subscribedApps.any { it !in nativePresetAppPackages }
    val allThirdParty = subscribedApps.isNotEmpty() && subscribedApps.none { it in nativePresetAppPackages }
    val note = when {
        allThirdParty -> "当前仅订阅三方应用，需附近直连才可推送"
        hasThirdParty -> "云端仅推送预设应用，三方应用需附近直连"
        else -> null
    }
    val tone = if (allThirdParty) BadgeTone.WARNING else BadgeTone.PRIMARY
    return NativeDeviceReachability("云端在线", tone, note)
}
