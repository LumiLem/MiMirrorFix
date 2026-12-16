package com.xiaomi.mirror.fix.ui.notifications

import com.xiaomi.mirror.fix.bridge.NotifyHistoryStore
import com.xiaomi.mirror.fix.ui.NotifyHistoryEntry
import com.xiaomi.mirror.fix.ui.components.BadgeTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class NotificationHistoryModelsTest {

    private fun sampleEntry(
        id: String = "1",
        timestampMs: Long = System.currentTimeMillis(),
        lastTimestampMs: Long = timestampMs,
        channel: String = NotifyHistoryStore.CHANNEL_VA,
        direction: String = NotifyHistoryStore.DIR_OUTGOING,
        packageName: String = "com.tencent.mm",
        appName: String = "微信",
        peerId: String = "dev_pad",
        peerName: String = "Xiaomi Pad",
        title: String = "张三",
        content: String = "晚上一起吃饭吗",
        transport: String = NotifyHistoryStore.TRANSPORT_CLOUD,
        status: String = NotifyHistoryStore.STATUS_SENT,
        reason: String = "已通过超级小爱转发",
        extra: String = "",
        debugInfo: String = "",
        repeatCount: Int = 1
    ) = NotifyHistoryEntry(
        id = id,
        timestampMs = timestampMs,
        channel = channel,
        direction = direction,
        packageName = packageName,
        appName = appName,
        peerId = peerId,
        peerName = peerName,
        title = title,
        content = content,
        transport = transport,
        status = status,
        reason = reason,
        extra = extra,
        debugInfo = debugInfo,
        repeatCount = repeatCount,
        lastTimestampMs = lastTimestampMs
    )

    @Test
    fun filterEntries_supportsDimensionsAppLabelFallbackAndHideContent() {
        val now = System.currentTimeMillis()
        val normalEntry = sampleEntry(id = "a", timestampMs = now)
        val focusEntry = sampleEntry(
            id = "b",
            timestampMs = now - 1000L,
            channel = NotifyHistoryStore.CHANNEL_MILINK,
            direction = NotifyHistoryStore.DIR_INCOMING,
            packageName = "com.sankuai.meituan",
            appName = "",
            peerId = "dev_phone",
            peerName = "Xiaomi 14",
            title = "骑手正在配送",
            content = "预计 12:30 送达",
            transport = NotifyHistoryStore.TRANSPORT_NEARBY,
            status = NotifyHistoryStore.STATUS_RECEIVED,
            reason = "已收到 · 超级岛样式还原"
        )
        val otpEntry = sampleEntry(
            id = "c",
            timestampMs = now - 2000L,
            packageName = "com.android.mms",
            appName = "短信",
            title = "验证码 123456",
            content = "请勿泄露给他人",
            status = NotifyHistoryStore.STATUS_BLOCKED,
            reason = "验证码拦截"
        )
        val all = listOf(normalEntry, focusEntry, otpEntry)
        val labels = mapOf("com.sankuai.meituan" to "美团")

        assertEquals(
            listOf("b"),
            HistoryFilterState(
                channel = HistoryChannelFilter.NATIVE,
                direction = HistoryDirectionFilter.INCOMING,
                status = HistoryStatusFilter.RECEIVED,
                transport = HistoryTransportFilter.NEARBY,
                kind = HistoryKindFilter.FOCUS_ISLAND,
                deviceKey = "dev_phone",
                packageName = "com.sankuai.meituan"
            ).filterEntries(all, hideContent = false, appLabels = labels).map { it.id }
        )

        // Fallback label search should match even when entry.appName is empty
        assertEquals(
            listOf("b"),
            HistoryFilterState(query = "美团").filterEntries(all, hideContent = false, appLabels = labels)
                .map { it.id }
        )

        // With hideContent=true, content text must NOT match search query
        assertTrue(
            HistoryFilterState(query = "晚上一起吃饭")
                .filterEntries(all, hideContent = true, appLabels = labels)
                .isEmpty()
        )
        assertEquals(
            listOf("a"),
            HistoryFilterState(query = "晚上一起吃饭")
                .filterEntries(all, hideContent = false, appLabels = labels)
                .map { it.id }
        )
    }

    @Test
    fun historyKindOf_distinguishesVerifyCodeFocusIslandAndNormal() {
        val otp = sampleEntry(reason = "验证码自动放行")
        val focus = sampleEntry(reason = "超级岛同步", extra = "focus")
        val mixedFocusOtp = sampleEntry(reason = "超级岛/验证码")
        val normal = sampleEntry(reason = "普通转发")

        assertEquals(HistoryKindFilter.VERIFY_CODE, historyKindOf(otp))
        assertEquals("验证码", kindLabelOf(otp))

        assertEquals(HistoryKindFilter.FOCUS_ISLAND, historyKindOf(focus))
        assertEquals("超级岛", kindLabelOf(focus))

        assertEquals(HistoryKindFilter.FOCUS_ISLAND, historyKindOf(mixedFocusOtp))

        assertEquals(HistoryKindFilter.NORMAL, historyKindOf(normal))
        assertEquals("", kindLabelOf(normal))
    }

    @Test
    fun groupHistoryEntriesByDay_handlesTodayYesterdayEarlierYearsAndCoalescedTimestamp() {
        val cal = Calendar.getInstance()
        val todayNoon = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val yesterdayNoon = (cal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val prevYearNoon = (cal.clone() as Calendar).apply {
            add(Calendar.YEAR, -1)
            set(Calendar.MONTH, Calendar.JUNE)
            set(Calendar.DAY_OF_MONTH, 15)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val coalescedToday = sampleEntry(
            id = "coalesced",
            timestampMs = yesterdayNoon,
            lastTimestampMs = todayNoon
        )
        val yesterdayEntry = sampleEntry(id = "yesterday", timestampMs = yesterdayNoon)
        val prevYearEntry = sampleEntry(id = "prevYear", timestampMs = prevYearNoon)
        val unknownEntry = sampleEntry(id = "unknown", timestampMs = 0L, lastTimestampMs = 0L)

        val groups = groupHistoryEntriesByDay(
            listOf(coalescedToday, yesterdayEntry, prevYearEntry, unknownEntry)
        ).toMap()

        assertEquals(listOf("coalesced"), groups["今天"]?.map { it.id })
        assertEquals(listOf("yesterday"), groups["昨天"]?.map { it.id })
        val expectedPrevYearLabel = historyDayLabel(prevYearNoon)
        assertTrue(expectedPrevYearLabel.contains("年"))
        assertEquals(listOf("prevYear"), groups[expectedPrevYearLabel]?.map { it.id })
        assertEquals(listOf("unknown"), groups["更早"]?.map { it.id })
    }

    @Test
    fun buildHistoryExport_andDetailText_respectMaskingAndMetadata() {
        val entry = sampleEntry(
            title = "绝密标题",
            content = "敏感验证码 889900",
            debugInfo = "channel=va; retry=1",
            repeatCount = 3,
            lastTimestampMs = System.currentTimeMillis()
        )

        val maskedExport = buildHistoryExport(
            entries = listOf(entry),
            hideContent = true,
            envSummary = "LibXposed | 2.0"
        )
        assertTrue(maskedExport.contains("运行环境: LibXposed | 2.0"))
        assertTrue(maskedExport.contains("隐私模式：标题与正文已隐藏"))
        assertTrue(maskedExport.contains("调试: channel=va; retry=1"))
        assertFalse(maskedExport.contains("绝密标题"))
        assertFalse(maskedExport.contains("889900"))

        val unmaskedExport = buildHistoryExport(listOf(entry), hideContent = false)
        assertTrue(unmaskedExport.contains("标题: 绝密标题"))
        assertTrue(unmaskedExport.contains("正文: 敏感验证码 889900"))

        val detail = buildHistoryDetailText(entry)
        assertTrue(detail.contains("重复: 3 次"))
        assertTrue(detail.contains("技术详情: channel=va; retry=1"))
    }

    @Test
    fun statusTones_withdrawnAndCardReasonSummary_behaveConsistently() {
        val sent = sampleEntry(status = NotifyHistoryStore.STATUS_SENT, reason = "已通过云端发出")
        val received = sampleEntry(status = NotifyHistoryStore.STATUS_RECEIVED, reason = "已收到 · 超级岛样式")
        val withdrawn = sampleEntry(
            status = NotifyHistoryStore.STATUS_RECEIVED,
            reason = "已收到 · 超级岛样式 · 已随手机端关闭自动撤回"
        )
        val redirect = sampleEntry(status = NotifyHistoryStore.STATUS_SENT, reason = "已自动改用附近直连发出")
        val blocked = sampleEntry(status = NotifyHistoryStore.STATUS_BLOCKED, reason = "已拦截：该应用在拒收名单中")
        val failed = sampleEntry(status = NotifyHistoryStore.STATUS_FAILED, reason = "发送异常: timeout")

        assertEquals(BadgeTone.PRIMARY, statusToneOf(sent))
        assertEquals(BadgeTone.SUCCESS, statusToneOf(received))
        assertEquals(BadgeTone.NEUTRAL, statusToneOf(withdrawn))
        assertEquals("已撤回", statusLabelOf(withdrawn))
        assertEquals(BadgeTone.WARNING, statusToneOf(blocked))
        assertEquals(BadgeTone.ERROR, statusToneOf(failed))

        assertEquals("", cardReasonSummary(sent))
        assertEquals("", cardReasonSummary(received))
        assertEquals("已收到 · 超级岛样式 · 已随手机端关闭自动撤回", cardReasonSummary(withdrawn))
        assertEquals("已自动改用附近直连发出", cardReasonSummary(redirect))
        assertEquals("已拦截：该应用在拒收名单中", cardReasonSummary(blocked))
        assertEquals("发送异常: timeout", cardReasonSummary(failed))

        val outgoingWithdrawn = sampleEntry(
            status = NotifyHistoryStore.STATUS_SENT,
            reason = "已发出 · 超级岛样式 · 已同步撤回"
        )
        assertTrue(isWithdrawnEntry(outgoingWithdrawn))
        assertEquals("已撤回", statusLabelOf(outgoingWithdrawn))
        assertEquals(BadgeTone.NEUTRAL, statusToneOf(outgoingWithdrawn))

        val debugEntry = sampleEntry(
            status = NotifyHistoryStore.STATUS_DEBUG,
            reason = "点击跳转 · 兜底找回 (active_focus)"
        )
        assertEquals("调试", statusLabelOf(debugEntry))
        assertEquals(BadgeTone.NEUTRAL, statusToneOf(debugEntry))
    }
}
