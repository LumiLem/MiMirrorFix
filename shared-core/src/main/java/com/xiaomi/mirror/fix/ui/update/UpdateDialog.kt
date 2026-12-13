package com.xiaomi.mirror.fix.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import com.xiaomi.mirror.fix.ui.components.StatusBadge
import com.xiaomi.mirror.fix.ui.layout.AdaptiveGlassDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

sealed interface UpdateDialogState {
    data class Available(
        val currentVersionLabel: String,
        val update: AppUpdateInfo
    ) : UpdateDialogState

    data class Error(val message: String) : UpdateDialogState
}

@Composable
internal fun UpdateDialogHost(
    state: UpdateDialogState?,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    var lastAvailable by remember { mutableStateOf<UpdateDialogState.Available?>(null) }
    if (state is UpdateDialogState.Available) {
        lastAvailable = state
    }

    val currentAvailable = (state as? UpdateDialogState.Available) ?: lastAvailable
    AdaptiveGlassDialog(
        show = state is UpdateDialogState.Available,
        title = "发现新版本",
        onDismissRequest = onDismiss
    ) {
        if (currentAvailable != null) {
            val info = currentAvailable.update
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusBadge(
                        text = if (info.isPrerelease) "测试版" else "正式版",
                        tone = if (info.isPrerelease) BadgeTone.WARNING else BadgeTone.SUCCESS
                    )
                    Text(
                        text = info.displayVersion,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    if (info.publishedDate.isNotEmpty()) {
                        Text(
                            text = info.publishedDate,
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }

                Text(
                    text = "当前版本: ${currentAvailable.currentVersionLabel}",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )

                if (!info.apkFileName.isNullOrBlank()) {
                    Text(
                        text = "已匹配适用本机的安装包",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MiuixTheme.colorScheme.dividerLine)
                )

                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 260.dp)
                        .verticalScroll(scrollState)
                        .padding(vertical = 2.dp)
                ) {
                    Text(
                        text = formatReleaseNotes(info.changelog),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassDialogButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("稍后再说", style = MiuixTheme.textStyles.button)
                        }
                        GlassDialogButton(
                            onClick = {
                                val target = info.directApkUrl ?: info.releasePageUrl
                                onDismiss()
                                onOpenUrl(target)
                            },
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (info.directApkUrl != null) "下载安装包" else "前往下载",
                                style = MiuixTheme.textStyles.button
                            )
                        }
                    }
                    if (info.directApkUrl != null) {
                        GlassDialogButton(
                            onClick = {
                                onDismiss()
                                onOpenUrl(info.releasePageUrl)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("在浏览器查看详情", style = MiuixTheme.textStyles.button)
                        }
                    }
                }
            }
        }
    }

    var lastErrorMsg by remember { mutableStateOf("") }
    if (state is UpdateDialogState.Error) {
        lastErrorMsg = state.message
    }
    AdaptiveGlassDialog(
        show = state is UpdateDialogState.Error,
        title = "检查更新失败",
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (lastErrorMsg.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = lastErrorMsg,
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassDialogButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("关闭", style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        onDismiss()
                        onOpenUrl(AppUpdateChecker.RELEASES_PAGE_URL)
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("前往发布页", style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}

private fun formatReleaseNotes(raw: String): String {
    if (raw.isBlank()) return "暂无更新日志"
    return raw.lineSequence()
        .map { line ->
            line.trimEnd()
                .replace(Regex("^#{1,6}\\s*"), "")
                .replace(Regex("^>\\s?"), "")
                .replace("**", "")
                .replace("`", "")
        }
        .filterNot { it.startsWith("每次推送至主分支都会自动更新此测试版") }
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
        .ifEmpty { "暂无更新日志" }
}
