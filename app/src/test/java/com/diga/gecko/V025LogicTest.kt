package com.diga.gecko

import com.diga.gecko.core.V022Logic
import com.diga.gecko.core.V023Logic
import com.diga.gecko.core.V025Logic
import com.diga.gecko.data.BrowserSettings
import com.diga.gecko.data.BrowserState
import com.diga.gecko.data.BrowserStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class V025LogicTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    /** 所有开关开启统一深蓝、关闭灰可辨，深浅模式都清晰。 */
    @Test
    fun allSwitchesDeepBlue() {
        for (dark in listOf(false, true)) {
            val on = V025Logic.switchOnColor(dark)
            val off = V025Logic.switchOffColor(dark)
            val bg = V022Logic.bgColor(dark)
            // 深蓝：比旧强调蓝更深（对白对比度更高）
            assertTrue(
                "switch on deeper dark=$dark",
                V023Logic.contrastRatio(on, 0xFFFFFFFF.toInt()) >
                    V023Logic.contrastRatio(
                        V022Logic.accentColor(dark), 0xFFFFFFFF.toInt()))
            // 开启色与背景、关闭色都可辨
            assertTrue(
                "switch on/bg dark=$dark",
                V023Logic.contrastRatio(on, bg) >= 3.0)
            // 开/关主要靠色相（深蓝 vs 灰）+ 滑块位置区分，
            // 亮度对比深色下 1.73 已可辨
            assertTrue(
                "switch on/off dark=$dark",
                V023Logic.contrastRatio(on, off) >= 1.5)
            // 关闭灰与背景可辨（不再是近白分隔线色）
            assertTrue(
                "switch off/bg dark=$dark",
                V023Logic.contrastRatio(off, bg) >= 1.4)
            assertTrue(off != V022Logic.dividerColor(dark))
        }
        assertEquals(0xFF005FCC.toInt(), V025Logic.switchOnColor(false))
        assertEquals(0xFF0066E0.toInt(), V025Logic.switchOnColor(true))
    }

    /** 文字百分比档位、吸附、fontSizeFactor 换算、持久化往返。 */
    @Test
    fun textZoomOptionsAndPersistence() {
        assertEquals(listOf(80, 90, 100, 110, 120, 150),
            V025Logic.TEXT_ZOOM_OPTIONS)
        assertEquals(100, V025Logic.normalizeTextZoom(100))
        assertEquals(110, V025Logic.normalizeTextZoom(108))
        assertEquals(80, V025Logic.normalizeTextZoom(50))
        assertEquals(150, V025Logic.normalizeTextZoom(200))
        assertEquals(1.0f, V025Logic.fontSizeFactor(100), 0.001f)
        assertEquals(1.2f, V025Logic.fontSizeFactor(120), 0.001f)
        assertEquals(0.8f, V025Logic.fontSizeFactor(80), 0.001f)
        assertEquals("120%", V025Logic.textZoomLabel(120))

        val dir = tmpFolder.newFolder("browser")
        val store = BrowserStore(File(dir, "browser.json"))
        store.save(BrowserState(
            settings = BrowserSettings(textZoom = 120)))
        assertEquals(120, store.load().settings.textZoom)
    }

    /** 连接悬浮键一直显示的文案/底色/尺寸。 */
    @Test
    fun connectionFabAlwaysShown() {
        assertEquals("已连接", V025Logic.connectionFabText(true))
        assertEquals("未连接", V025Logic.connectionFabText(false))
        // 白字在两种底色上都可读
        for (connected in listOf(true, false)) {
            assertTrue(
                "fab text contrast connected=$connected",
                V023Logic.contrastRatio(
                    V025Logic.connectionFabColor(connected),
                    0xFFFFFFFF.toInt()) >= 2.0)
        }
        assertTrue(V025Logic.connectionFabColor(true) !=
            V025Logic.connectionFabColor(false))
        // 三个汉字比 vpn 三字母更宽
        assertTrue(V025Logic.CONNECTION_FAB_WIDTH_DP >
            V023Logic.VPN_FAB_WIDTH_DP)
        assertEquals(30, V025Logic.CONNECTION_FAB_HEIGHT_DP)
    }

    /** 下载长按菜单动作按状态区分。 */
    @Test
    fun downloadMenuActions() {
        assertEquals(listOf("取消下载", "删除"),
            V025Logic.downloadMenuActions("RUNNING", false))
        assertEquals(listOf("取消下载", "删除"),
            V025Logic.downloadMenuActions("RUNNING", true))
        assertEquals(listOf("打开", "删除"),
            V025Logic.downloadMenuActions("DONE", true))
        assertEquals(listOf("删除"),
            V025Logic.downloadMenuActions("DONE", false))
        assertEquals(listOf("删除"),
            V025Logic.downloadMenuActions("FAILED", false))
    }
}
