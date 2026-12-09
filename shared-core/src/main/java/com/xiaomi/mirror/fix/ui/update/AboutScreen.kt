package com.xiaomi.mirror.fix.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import com.xiaomi.mirror.fix.ui.components.AppSymbols
import com.xiaomi.mirror.fix.ui.layout.AdaptiveDropdownPreference
import com.xiaomi.mirror.fix.ui.layout.AdaptiveSubpageScaffold
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AboutScreen(
    modulePackageName: String,
    moduleVersionLabel: String,
    frameworkSummary: String,
    updateChannel: UpdateChannel,
    autoCheckUpdate: Boolean,
    isCheckingUpdate: Boolean,
    updateStatusSummary: String,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onToggleAutoCheckUpdate: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenReleasesPage: () -> Unit,
    onBack: () -> Unit
) {
    val archLabel = if (modulePackageName == BridgeProtocol.PKG_LIBXPOSED) {
        "现代 Xposed (API 102)"
    } else {
        "传统 Xposed (API 82)"
    }

    AdaptiveSubpageScaffold(
        title = "关于与更新",
        onBack = onBack
    ) {
        item(key = "about_hero") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppSymbols.Interconnect,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        text = "小米跨设备通知增强",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "MiMirrorFix $moduleVersionLabel",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "$archLabel · 作者: 柠小芒",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        item(key = "about_update_title") {
            SmallTitle(text = "版本更新")
        }
        item(key = "about_update_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                ArrowPreference(
                    title = "检查更新",
                    summary = if (isCheckingUpdate) "正在检查更新..." else updateStatusSummary,
                    enabled = !isCheckingUpdate,
                    onClick = onCheckUpdate
                )
                AdaptiveDropdownPreference(
                    title = "更新通道",
                    summary = updateChannel.summary,
                    items = remember { UpdateChannel.entries.map { it.label } },
                    selectedIndex = UpdateChannel.entries.indexOf(updateChannel).coerceAtLeast(0),
                    onSelectedIndexChange = { idx ->
                        UpdateChannel.entries.getOrNull(idx)?.let(onChangeUpdateChannel)
                    }
                )
                SwitchPreference(
                    title = "打开时自动检查更新",
                    summary = "仅打开应用时检查一次，不会在后台联网",
                    checked = autoCheckUpdate,
                    onCheckedChange = onToggleAutoCheckUpdate
                )
            }
        }

        item(key = "about_info_title") {
            SmallTitle(text = "模块信息")
        }
        item(key = "about_info_card") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                if (frameworkSummary.isNotBlank()) {
                    BasicComponent(
                        title = "运行框架",
                        summary = frameworkSummary
                    )
                }
                BasicComponent(
                    title = "应用包名",
                    summary = modulePackageName
                )
                ArrowPreference(
                    title = "项目发布页",
                    summary = "前往 GitHub 查看历史版本与说明",
                    onClick = onOpenReleasesPage
                )
            }
        }
    }
}
