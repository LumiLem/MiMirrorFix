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
    ERROR,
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

internal object AppStatusColors {
    private val SuccessContainerLight = Color(0xFFDFFAE4)
    private val SuccessContainerDark = Color(0xFF1B3A24)
    private val SuccessContentLight = Color(0xFF1A7F37)
    private val SuccessContentDark = Color(0xFF6FE393)
    private val SuccessAccent = Color(0xFF36D167)

    private val WarningContainerLight = Color(0xFFFFF1D6)
    private val WarningContainerDark = Color(0xFF3E2E14)
    private val WarningContentLight = Color(0xFF9A5B00)
    private val WarningContentDark = Color(0xFFFFCA6E)

    private val PrimaryBadgeContainerLight = Color(0xFFE5EFFF)
    private val PrimaryBadgeContainerDark = Color(0xFF1D314F)

    private val BannerDangerContainerLight = Color(0xFFFFE5E3)
    private val BannerDangerContainerDark = Color(0xFF3E1C1A)
    private val BannerDangerAccent = Color(0xFFFF5A52)
    private val ErrorContentLight = Color(0xFFD32F2F)
    private val ErrorContentDark = Color(0xFFFF8A80)

    @Composable
    fun bannerContainer(isActivated: Boolean, isDark: Boolean): Color = when {
        isActivated && !isDark -> SuccessContainerLight
        isActivated -> SuccessContainerDark
        !isDark -> BannerDangerContainerLight
        else -> BannerDangerContainerDark
    }

    fun bannerAccent(isActivated: Boolean): Color =
        if (isActivated) SuccessAccent else BannerDangerAccent

    @Composable
    fun statusTextColor(tone: BadgeTone, isDark: Boolean): Color = when (tone) {
        BadgeTone.PRIMARY -> MiuixTheme.colorScheme.primary
        BadgeTone.SUCCESS -> if (isDark) SuccessContentDark else SuccessContentLight
        BadgeTone.WARNING -> if (isDark) WarningContentDark else WarningContentLight
        BadgeTone.ERROR -> MiuixTheme.colorScheme.error
        BadgeTone.NEUTRAL -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }

    @Composable
    fun badgeColors(
        tone: BadgeTone,
        isDark: Boolean,
        monetEnabled: Boolean
    ): Pair<Color, Color> = when (tone) {
        BadgeTone.SUCCESS -> if (!isDark) {
            SuccessContainerLight to SuccessContentLight
        } else {
            SuccessContainerDark to SuccessContentDark
        }
        BadgeTone.PRIMARY -> if (monetEnabled) {
            MiuixTheme.colorScheme.secondaryContainer to MiuixTheme.colorScheme.primary
        } else if (!isDark) {
            PrimaryBadgeContainerLight to MiuixTheme.colorScheme.primary
        } else {
            PrimaryBadgeContainerDark to MiuixTheme.colorScheme.primary
        }
        BadgeTone.WARNING -> if (!isDark) {
            WarningContainerLight to WarningContentLight
        } else {
            WarningContainerDark to WarningContentDark
        }
        BadgeTone.ERROR -> if (!isDark) {
            BannerDangerContainerLight to ErrorContentLight
        } else {
            BannerDangerContainerDark to ErrorContentDark
        }
        BadgeTone.NEUTRAL -> {
            MiuixTheme.colorScheme.secondaryContainer to MiuixTheme.colorScheme.onSurfaceVariantSummary
        }
    }
}

@Composable
internal fun StatusBadge(
    text: String,
    tone: BadgeTone
) {
    val isDark = LocalAppDarkMode.current
    val monetEnabled = LocalAppMonetEnabled.current
    val (bg, fg) = AppStatusColors.badgeColors(tone = tone, isDark = isDark, monetEnabled = monetEnabled)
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
