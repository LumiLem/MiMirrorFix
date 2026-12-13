package com.xiaomi.mirror.fix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ConfigBackupDialogHost(
    showMenu: Boolean,
    pendingRestore: ConfigBackupPayload?,
    vaAlive: Boolean,
    isRestoring: Boolean,
    onDismissMenu: () -> Unit,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit,
    onDismissRestore: () -> Unit,
    onConfirmRestore: (ConfigBackupPayload) -> Unit
) {
    AdaptiveGlassDialog(
        show = showMenu,
        title = "备份与恢复",
        onDismissRequest = onDismissMenu
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "备份包含模块开关、外观设置、历史选项、本机拒收名单与转发规则，不含历史通知正文。",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassDialogButton(
                        onClick = {
                            onDismissMenu()
                            onImportClick()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("导入配置", style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            onDismissMenu()
                            onExportClick()
                        },
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("导出配置", style = MiuixTheme.textStyles.button)
                    }
                }
                GlassDialogButton(
                    onClick = onDismissMenu,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }

    var lastRestore by remember { mutableStateOf<ConfigBackupPayload?>(null) }
    if (pendingRestore != null) {
        lastRestore = pendingRestore
    }
    val activeRestore = pendingRestore ?: lastRestore
    AdaptiveGlassDialog(
        show = pendingRestore != null,
        title = "确认恢复配置",
        onDismissRequest = {
            if (!isRestoring) onDismissRestore()
        }
    ) {
        if (activeRestore != null) {
            val summary = remember(activeRestore) { ConfigBackupCodec.summarize(activeRestore) }
            val hasVaItems = summary.forwardRuleCount > 0 || summary.blockedPackageCount > 0
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (summary.deviceModel.isNotBlank()) {
                        Text(
                            text = "来源设备：${summary.deviceModel}",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    if (summary.exportedAtMs > 0L) {
                        val timeText = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                            .format(Date(summary.exportedAtMs))
                        Text(
                            text = "导出时间：$timeText",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    val parts = buildList {
                        if (summary.featureCount > 0) add("模块开关 ${summary.featureCount} 项")
                        if (summary.hasAppearance || summary.hasUiSettings) add("外观与界面偏好")
                        if (summary.forwardRuleCount > 0) add("转发规则 ${summary.forwardRuleCount} 条")
                        if (summary.blockedPackageCount > 0) add("拒收应用 ${summary.blockedPackageCount} 个")
                    }
                    Text(
                        text = if (parts.isEmpty()) "配置项为空" else "将恢复：${parts.joinToString("、")}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 20.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    if (hasVaItems && !vaAlive) {
                        Text(
                            text = "提示：超级小爱未连接，本次将跳过转发规则与拒收名单。",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.error
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassDialogButton(
                        onClick = onDismissRestore,
                        enabled = !isRestoring,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("取消", style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = { onConfirmRestore(activeRestore) },
                        enabled = !isRestoring,
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isRestoring) "恢复中…" else "开始恢复",
                            style = MiuixTheme.textStyles.button
                        )
                    }
                }
            }
        }
    }
}
