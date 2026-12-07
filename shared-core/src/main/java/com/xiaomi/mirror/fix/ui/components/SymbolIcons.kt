package com.xiaomi.mirror.fix.ui.components

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.PadDevice
import top.yukonga.miuix.kmp.icon.symbol.Phone
import top.yukonga.miuix.kmp.icon.symbol.Refresh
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

    val Notifications: ImageVector get() = vectorOf(MiuixIcons.Symbol.Notifications)
    val Interconnect: ImageVector get() = vectorOf(MiuixIcons.Symbol.XiaomiOneFingerLink)
    val ModuleSettings: ImageVector get() = vectorOf(MiuixIcons.Symbol.AppSettings)
    val Refresh: ImageVector get() = vectorOf(MiuixIcons.Symbol.Refresh)
    val ChevronForward: ImageVector get() = vectorOf(MiuixIcons.Symbol.ChevronForward)
    val Info: ImageVector get() = vectorOf(MiuixIcons.Symbol.Info)
    val Delete: ImageVector get() = vectorOf(MiuixIcons.Symbol.Delete)
    val Add: ImageVector get() = vectorOf(MiuixIcons.Symbol.Add)
    val Search: ImageVector get() = vectorOf(MiuixIcons.Symbol.Search)
    val Pad: ImageVector get() = vectorOf(MiuixIcons.Symbol.PadDevice)
    val Phone: ImageVector get() = vectorOf(MiuixIcons.Symbol.Phone)
}
