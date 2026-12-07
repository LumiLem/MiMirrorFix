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
    onOpenNativeNotificationSettings: () -> Unit
) {
    item(key = "native_core_title") { SmallTitle(text = "小米原生通知 · 通用与解锁 (com.milink.service)") }

    item(key = "native_core_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            val nativeBridgeSummary = if (nativeNotifyState.alive) {
                buildString {
                    append("${nativeNotifyState.processName.ifBlank { "crossdeviceservice" }} · ")
                    append("形态:${if (isTablet) "平板" else "手机"} · ")
                    append("互联总开关:${if (nativeNotifyState.connectionServiceEnabled) "开" else "关"} · ")
                    append("隐私:${if (nativeNotifyState.privacyEnabled) "已授权" else "未开启"}")
                }
            } else {
                nativeNotifyState.error ?: "通道未连接（请在 LSPosed 勾选 com.milink.service 并重启）"
            }

            BasicComponent(
                title = if (nativeNotifyState.alive) "原生通道已挂载" else "原生通道未连接",
                summary = nativeBridgeSummary
            )

            if (isTablet) {
                SwitchPreference(
                    title = "解锁平板原生跨设备通知",
                    summary = if (unlockPadNativeNotify) {
                        "已开启：放开平板入口、发现能力与本地订阅兜底"
                    } else {
                        "已关闭：恢复系统默认限制（平板原生通道停用）"
                    },
                    checked = unlockPadNativeNotify,
                    onCheckedChange = onToggleUnlockPadNativeNotify
                )
            }

            SwitchPreference(
                title = if (isTablet) "允许平板与手机双向同步" else "允许发现并连接平板设备",
                summary = if (isTablet) {
                    if (nativeBidirectional) {
                        "已开启：允许平板反向推送通知给手机（及被手机发现）"
                    } else {
                        "已关闭：默认仅允许接收来自手机的通知"
                    }
                } else {
                    if (nativeBidirectional) {
                        "已开启：手机可发现并连接平板（原生仅支持手机↔手机）"
                    } else {
                        "已关闭：保持原生仅手机↔手机发现范围"
                    }
                },
                checked = nativeBidirectional,
                onCheckedChange = onToggleNativeBidirectional
            )

            SwitchPreference(
                title = "突破 6 应用白名单限制",
                summary = if (nativeAllApps) {
                    "已开启：收发任意第三方应用通知（手机↔手机/平板均需双方装模块）"
                } else {
                    "已关闭：仅限微信/QQ/飞书/钉钉/企微/短信"
                },
                checked = nativeAllApps,
                onCheckedChange = onToggleNativeAllApps
            )

            SwitchPreference(
                title = "亮屏也同步发送（去除锁屏限制）",
                summary = if (nativeBypassLockScreen) {
                    "已开启：本机亮屏解锁使用时也会同步发送"
                } else {
                    "已关闭：仅本机息屏或锁屏时发送（原生策略）"
                },
                checked = nativeBypassLockScreen,
                onCheckedChange = onToggleNativeBypassLockScreen
            )

            if (legacyNotifySwitch != null) {
                SwitchPreference(
                    title = "系统跨设备通知总开关",
                    summary = "控制跨设备通知整体能力 (share_notification: ${if (legacyNotifySwitch.checked) "开启" else "关闭"})",
                    checked = legacyNotifySwitch.checked,
                    onCheckedChange = onToggleLegacyShareNotification
                )
            }

            ArrowPreference(
                title = "打开系统原生通知设置页",
                summary = "前往设备互联「跨设备通知」系统管理页",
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
    item(key = "native_receive_title") { SmallTitle(text = "作为接收端 · 订阅并接收远端通知") }

    item(key = "native_receive_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (isTablet) {
                SwitchPreference(
                    title = "平板近场接收 (WLAN 直连)",
                    summary = if (nativeNotifyState.padReceiveEnabled) {
                        "已开启：接收局域网其他设备推送的通知（支持点击开小窗）"
                    } else {
                        "已关闭：暂停在本平板弹窗显示跨设备通知"
                    },
                    checked = nativeNotifyState.padReceiveEnabled,
                    onCheckedChange = onTogglePadReceiveState
                )
            } else {
                BasicComponent(
                    title = "手机接收能力状态",
                    summary = if (nativeBidirectional) {
                        "已开启跨形态连接：下方可扫描并订阅手机或平板的通知"
                    } else {
                        "手机原生支持接收其他手机通知；如需接收平板，请在上方开启「允许发现并连接平板设备」"
                    }
                )
            }

            if (mergedNativeDevices.isEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "暂未扫描到附近的同账号设备。请确保两端登录同一小米账号、开启蓝牙与同一 WLAN，并在「设备互联」开启总开关。",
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
                            text = "手动输入 ID",
                            onClick = onShowManualNativeDialog,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                mergedNativeDevices.forEachIndexed { idx, dev ->
                    val sub = nativeReceiveSubMap[dev.deviceId]
                    val subCount = sub?.apps?.size ?: 0
                    val badges = buildList {
                        add(dev.deviceTypeName to BadgeTone.PRIMARY)
                        add(
                            if (dev.isOnline) "近场在线" to BadgeTone.SUCCESS
                            else "离线/缓存" to BadgeTone.NEUTRAL
                        )
                        add(
                            when {
                                subCount <= 0 -> "未订阅" to BadgeTone.WARNING
                                sub?.deviceSwitch == 0 -> "已暂停 $subCount 应用" to BadgeTone.NEUTRAL
                                else -> "已订阅 $subCount 应用" to BadgeTone.SUCCESS
                            }
                        )
                    }
                    val previewApps = sub?.apps?.take(4)
                        ?.joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                        .orEmpty()
                    val subtitle = if (subCount > 0) {
                        "已订阅: $previewApps${if (subCount > 4) " 等${subCount}个" else ""} · 点击管理"
                    } else {
                        "ID: ${dev.deviceId} · 点击配置并订阅该设备通知"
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
                    title = "重新扫描附近可订阅设备",
                    summary = "触发 Lyra 蓝牙/WLAN 发现并刷新列表",
                    onClick = onStartNativeDiscovery
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "手动指定设备 ID 订阅",
                    summary = "输入远端 deviceId 管理接收订阅",
                    onClick = onShowManualNativeDialog
                )
            }
        }
    }

    item(key = "native_send_title") { SmallTitle(text = "作为发送端 · 向远端发送本机通知") }

    item(key = "native_send_card") {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            if (isTablet && !nativeBidirectional) {
                BasicComponent(
                    title = "平板向外发送提示",
                    summary = "当前未开启「允许平板与手机双向同步」，如需向手机发送本平板通知请在左侧开启"
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            }

            if (nativeNotifyState.sendSubscriptions.isEmpty()) {
                BasicComponent(
                    title = "当前无远端设备订阅本机 (0)",
                    summary = "需在接收端设备的「跨设备通知」中扫描并订阅本机；如需突破 6 应用或亮屏限制，保留设置即可"
                )
            } else {
                nativeNotifyState.sendSubscriptions.forEachIndexed { idx, entry ->
                    val previewApps = entry.apps.take(4)
                        .joinToString("、") { pkg -> appLabelMap[pkg] ?: pkg }
                    DeviceListItemRow(
                        title = "→ ${entry.deviceName.ifBlank { entry.deviceId }} (${entry.deviceTypeName})",
                        badges = listOf(
                            (if (entry.deviceSwitch == 1) "发送开启" else "发送暂停") to
                                (if (entry.deviceSwitch == 1) BadgeTone.SUCCESS else BadgeTone.NEUTRAL),
                            "${entry.apps.size} 应用" to BadgeTone.PRIMARY
                        ),
                        subtitle = "已订阅本机: ${previewApps.ifBlank { "无" }}${if (entry.apps.size > 4) " 等" else ""} · 点击管理或暂停/移除",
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
