package com.diga.gecko

import com.diga.gecko.core.V022Logic
import com.diga.gecko.core.V023Logic
import com.diga.gecko.core.V026Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V026LogicTest {

    /** 所有开关开启统一蓝色（v0.2.28）、关闭灰可辨，深浅模式都清晰。 */
    @Test
    fun allSwitchesBlue() {
        for (dark in listOf(false, true)) {
            val on = V026Logic.switchOnColor(dark)
            val off = V026Logic.switchOffColor(dark)
            val bg = V022Logic.bgColor(dark)
            // 蓝色：B 通道明显高于 R/G
            val r = (on shr 16) and 0xFF
            val g = (on shr 8) and 0xFF
            val b = on and 0xFF
            assertTrue("blue hue dark=$dark", b > r + 40 && b > g + 40)
            assertTrue(
                "switch on/bg dark=$dark",
                V023Logic.contrastRatio(on, bg) >= 3.0)
            assertTrue(
                "switch on/off dark=$dark",
                V023Logic.contrastRatio(on, off) >= 1.5)
            assertTrue(
                "switch off/bg dark=$dark",
                V023Logic.contrastRatio(off, bg) >= 1.4)
        }
        assertEquals(0xFF007AFF.toInt(), V026Logic.switchOnColor(false))
        assertEquals(0xFF0A84FF.toInt(), V026Logic.switchOnColor(true))
    }

    /** 下拉刷新判定：顶部竖直下拉触发，其余情形不抢手势。 */
    @Test
    fun pullRefreshDecision() {
        val trigger = 72f * 3 // 假设 density=3 的 px
        val edge = 36f * 3
        // 顶部、中间起点、竖直下拉超触发距离 -> 刷新
        assertTrue(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger + 10, dxPx = 5f, scrollY = 0,
            thresholdPx = trigger, startXPx = 500f, viewWidthPx = 1080,
            edgeZonePx = edge, home = false, fullscreen = false))
        // 页面不在顶部 -> 不触发（页面正常滚动）
        assertFalse(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger + 100, dxPx = 0f, scrollY = 200,
            thresholdPx = trigger, startXPx = 500f, viewWidthPx = 1080,
            edgeZonePx = edge, home = false, fullscreen = false))
        // 下拉不够 -> 不触发
        assertFalse(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger - 10, dxPx = 0f, scrollY = 0,
            thresholdPx = trigger, startXPx = 500f, viewWidthPx = 1080,
            edgeZonePx = edge, home = false, fullscreen = false))
        // 横向占主导 -> 不触发
        assertFalse(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger + 10, dxPx = trigger, scrollY = 0,
            thresholdPx = trigger, startXPx = 500f, viewWidthPx = 1080,
            edgeZonePx = edge, home = false, fullscreen = false))
        // 边缘手势区起点 -> 不抢边缘返回/前进
        assertFalse(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger + 100, dxPx = 0f, scrollY = 0,
            thresholdPx = trigger, startXPx = 10f, viewWidthPx = 1080,
            edgeZonePx = edge, home = false, fullscreen = false))
        assertFalse(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger + 100, dxPx = 0f, scrollY = 0,
            thresholdPx = trigger, startXPx = 1070f, viewWidthPx = 1080,
            edgeZonePx = edge, home = false, fullscreen = false))
        // 主页/全屏不触发
        assertFalse(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger + 100, dxPx = 0f, scrollY = 0,
            thresholdPx = trigger, startXPx = 500f, viewWidthPx = 1080,
            edgeZonePx = edge, home = true, fullscreen = false))
        assertFalse(V026Logic.pullRefreshShouldTrigger(
            dyPx = trigger + 100, dxPx = 0f, scrollY = 0,
            thresholdPx = trigger, startXPx = 500f, viewWidthPx = 1080,
            edgeZonePx = edge, home = false, fullscreen = true))
        assertEquals("下拉刷新", V026Logic.pullRefreshHint(10f, trigger))
        assertEquals("松开刷新",
            V026Logic.pullRefreshHint(trigger + 1, trigger))
    }

    /** 主页正方形入口与搜索框下移居中常量。 */
    @Test
    fun homeSquareEntriesAndSearch() {
        assertEquals(listOf("书签", "代理"), V026Logic.HOME_SQUARE_ENTRIES)
        assertEquals(52, V026Logic.HOME_ENTRY_BOX_DP)
        // 搜索框比旧版 64dp 明显下移
        assertTrue(V026Logic.HOME_SEARCH_TOP_PADDING_DP > 64)
        assertEquals(120, V026Logic.HOME_SEARCH_TOP_PADDING_DP)
    }

    /** 媒体服务启动失败只降级后台播放，不闪退。 */
    @Test
    fun mediaServiceDegrade() {
        assertFalse(V026Logic.mediaServiceDegraded(true))
        assertTrue(V026Logic.mediaServiceDegraded(false))
    }
}
