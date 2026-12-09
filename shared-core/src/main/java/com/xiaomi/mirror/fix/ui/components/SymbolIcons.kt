package com.xiaomi.mirror.fix.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.NotificationReminders
import top.yukonga.miuix.kmp.icon.symbol.PadDevice
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.Refresh as SymbolRefresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.XiaomiOneFingerLink
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import java.util.concurrent.ConcurrentHashMap

/**
 * 复用 MiuixIcons.Symbol 可变符号图标并缓存为静态 ImageVector，
 * 兼容 NavigationBarItem / GlassNavigationRail / IconButton 等接口。
 */
object AppSymbols {
    private val vectorCache = ConcurrentHashMap<VariableSymbol, ImageVector>()

    fun vectorOf(symbol: VariableSymbol): ImageVector =
        vectorCache.computeIfAbsent(symbol) { it.toImageVector(weight = SymbolWeights.Regular) }

    val Notifications: ImageVector get() = vectorOf(MiuixIcons.Symbol.NotificationReminders)
    val Interconnect: ImageVector get() = vectorOf(MiuixIcons.Symbol.XiaomiOneFingerLink)
    val ModuleSettings: ImageVector get() = vectorOf(MiuixIcons.Symbol.AppSettings)
    val ChevronForward: ImageVector get() = vectorOf(MiuixIcons.Symbol.ChevronForward)
    val Info: ImageVector get() = vectorOf(MiuixIcons.Symbol.Info)
    val Delete: ImageVector get() = vectorOf(MiuixIcons.Symbol.Delete)
    val Add: ImageVector get() = vectorOf(MiuixIcons.Symbol.Add)
    val Search: ImageVector get() = vectorOf(MiuixIcons.Symbol.Search)
    val Pad: ImageVector get() = vectorOf(MiuixIcons.Symbol.PadDevice)
    val Phone: ImageVector get() = vectorOf(MiuixIcons.Symbol.Phone)
    val Back: ImageVector get() = vectorOf(MiuixIcons.Symbol.Back)
    val ChevronBackward: ImageVector get() = vectorOf(MiuixIcons.Symbol.ChevronBackward)
    val Refresh: ImageVector get() = vectorOf(MiuixIcons.Symbol.SymbolRefresh)

    val History: ImageVector by lazy {
        ImageVector.Builder(
            name = "History",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(13f, 3f)
                curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f)
                horizontalLineTo(1f)
                lineTo(4.89f, 15.89f)
                lineTo(4.96f, 16.03f)
                lineTo(9f, 12f)
                horizontalLineTo(6f)
                curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f)
                curveTo(16.87f, 5f, 20f, 8.13f, 20f, 12f)
                curveTo(20f, 15.87f, 16.87f, 19f, 13f, 19f)
                curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f)
                lineTo(6.64f, 18.36f)
                curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
                curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f)
                curveTo(22f, 7.03f, 17.97f, 3f, 13f, 3f)
                close()
                moveTo(12f, 8f)
                verticalLineTo(13f)
                lineTo(16.28f, 15.54f)
                lineTo(17f, 14.33f)
                lineTo(13.5f, 12.25f)
                verticalLineTo(8f)
                horizontalLineTo(12f)
                close()
            }
        }.build()
    }
}
