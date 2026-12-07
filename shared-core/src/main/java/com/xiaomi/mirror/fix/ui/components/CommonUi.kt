package com.xiaomi.mirror.fix.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaomi.mirror.fix.ui.theme.LocalAppDarkMode
import com.xiaomi.mirror.fix.ui.theme.LocalAppMonetEnabled
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class BadgeTone {
    SUCCESS,
    PRIMARY,
    WARNING,
    NEUTRAL
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceListItemRow(
    title: String,
    badges: List<Pair<String, BadgeTone>>,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            if (badges.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    badges.forEach { (text, tone) ->
                        StatusBadge(text = text, tone = tone)
                    }
                }
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
        Icon(
            imageVector = AppSymbols.ChevronForward,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
internal fun StatusBadge(
    text: String,
    tone: BadgeTone
) {
    val isDark = LocalAppDarkMode.current
    val monetEnabled = LocalAppMonetEnabled.current
    val (bg, fg) = when (tone) {
        BadgeTone.SUCCESS -> if (!isDark) {
            Color(0xFFDFFAE4) to Color(0xFF1A7F37)
        } else {
            Color(0xFF1B3A24) to Color(0xFF6FE393)
        }
        BadgeTone.PRIMARY -> if (monetEnabled) {
            MiuixTheme.colorScheme.secondaryContainer to MiuixTheme.colorScheme.primary
        } else if (!isDark) {
            Color(0xFFE5EFFF) to MiuixTheme.colorScheme.primary
        } else {
            Color(0xFF1D314F) to MiuixTheme.colorScheme.primary
        }
        BadgeTone.WARNING -> if (!isDark) {
            Color(0xFFFFF1D6) to Color(0xFF9A5B00)
        } else {
            Color(0xFF3E2E14) to Color(0xFFFFCA6E)
        }
        BadgeTone.NEUTRAL -> if (!isDark) {
            Color(0xFFECEEF1) to MiuixTheme.colorScheme.onSurfaceVariantSummary
        } else {
            Color(0xFF2B2E33) to MiuixTheme.colorScheme.onSurfaceVariantSummary
        }
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
