package com.diga.gecko

import com.diga.gecko.core.V0212Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.abs

class V0212LogicTest {

    /**
     * 离屏渲染开关轨道（与 MainActivity solidSwitchTrack 同几何/
     * 同颜色数值）：底色铺满 -> 实心胶囊轨道 -> 白色圆钮，
     * 返回轨道采样点像素。2 倍缩放渲染，采样点避开圆钮与圆角。
     */
    private fun renderTrackPixel(
        kind: Int,
        dark: Boolean,
        checked: Boolean,
        bgArgb: Int,
    ): Int {
        val scale = 2
        val w = V0212Logic.TRACK_WIDTH_DP * scale
        val h = V0212Logic.TRACK_HEIGHT_DP * scale
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics() as Graphics2D
        g.setRenderingHint(
            RenderingHints.KEY_ANTIALIASING,
            RenderingHints.VALUE_ANTIALIAS_ON,
        )
        g.color = Color(bgArgb, true)
        g.fillRect(0, 0, w, h)
        val trackColor = if (checked) {
            V0212Logic.switchOnColor(kind, dark)
        } else {
            V0212Logic.switchOffColor(dark)
        }
        g.color = Color(trackColor, true)
        g.fillRoundRect(0, 0, w, h, h, h)
        // 圆钮：开在右端、关在左端，白色实心+描边
        val d = V0212Logic.THUMB_DIAMETER_DP * scale
        val inset = (h - d) / 2
        val thumbX = if (checked) w - d - inset else inset
        g.color = Color(V0212Logic.switchThumbColor(dark), true)
        g.fillOval(thumbX, inset, d, d)
        g.color = Color(V0212Logic.switchThumbStrokeColor(dark), true)
        g.drawOval(thumbX, inset, d - 1, d - 1)
        g.dispose()
        val (sx, sy) = V0212Logic.trackSamplePointDp(checked)
        return img.getRGB((sx * scale).toInt(), (sy * scale).toInt())
    }

    private fun assertPixelEquals(expected: Int, actual: Int, what: String) {
        assertEquals("$what alpha 应为 255（实心不泛白）",
            0xFF, (actual ushr 24) and 0xFF)
        for (shift in listOf(16, 8, 0)) {
            val e = (expected ushr shift) and 0xFF
            val a = (actual ushr shift) and 0xFF
            assertTrue(
                "$what 通道 shift=$shift 期望 $e 实际 $a",
                abs(e - a) <= 2,
            )
        }
    }

    @Test
    fun trackPixelsAreSolidOnWhiteAndBlack() {
        // 红（代理/链式）/绿（普通）/灰（关）× 深浅 × 开关 × 白底黑底：
        // 采样像素都应等于目标实心色，alpha=255，叠任何底都不泛白
        val kinds = listOf(
            V0212Logic.SWITCH_PROXY,
            V0212Logic.SWITCH_CHAIN,
            V0212Logic.SWITCH_NORMAL,
        )
        for (kind in kinds) for (dark in listOf(false, true)) {
            for (checked in listOf(true, false)) {
                val expected = if (checked) {
                    V0212Logic.switchOnColor(kind, dark)
                } else {
                    V0212Logic.switchOffColor(dark)
                }
                assertEquals("颜色值 alpha 恒 FF", 0xFF,
                    (expected ushr 24) and 0xFF)
                for (bg in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())) {
                    val pixel = renderTrackPixel(kind, dark, checked, bg)
                    assertPixelEquals(expected, pixel,
                        "kind=$kind dark=$dark checked=$checked bg=$bg")
                    // alpha 合成证明：实心色叠白/黑底都等于自身
                    assertEquals(expected,
                        V0212Logic.blendOver(expected, bg))
                }
            }
        }
        // v0.2.28：代理/链式/普通三者开启色统一实心蓝
        assertEquals(
            V0212Logic.switchOnColor(V0212Logic.SWITCH_PROXY, false),
            V0212Logic.switchOnColor(V0212Logic.SWITCH_CHAIN, false),
        )
        assertEquals(
            V0212Logic.switchOnColor(V0212Logic.SWITCH_PROXY, false),
            V0212Logic.switchOnColor(V0212Logic.SWITCH_NORMAL, false),
        )
        assertEquals(
            V0212Logic.switchOnColor(V0212Logic.SWITCH_PROXY, true),
            V0212Logic.switchOnColor(V0212Logic.SWITCH_NORMAL, true),
        )
    }

    @Test
    fun oldTranslucentTrackWouldWashOut() {
        // 旧实现等效模型：半透明轨道（alpha 约 30%）染深红色，
        // 叠白底合成后明显变浅成淡粉——像素断言能抓住这种泛白
        val blue = V0212Logic.switchOnColor(V0212Logic.SWITCH_PROXY, false)
        val translucent = (0x4D shl 24) or (blue and 0x00FFFFFF)
        val washed = V0212Logic.blendOver(translucent, 0xFFFFFFFF.toInt())
        assertTrue("半透明蓝叠白底应明显浅于实心蓝",
            ((washed ushr 8) and 0xFF) >
                ((blue ushr 8) and 0xFF) + 30)
    }

    @Test
    fun switchGeometryAndScale() {
        assertEquals(16f, V0212Logic.trackCornerRadiusDp(), 0.01f)
        assertTrue(V0212Logic.THUMB_DIAMETER_DP <
            V0212Logic.TRACK_HEIGHT_DP)
        assertEquals(1.3f,
            V0212Logic.switchScale(V0212Logic.SWITCH_PROXY), 0.01f)
        assertEquals(1f,
            V0212Logic.switchScale(V0212Logic.SWITCH_CHAIN), 0.01f)
        assertEquals(1f,
            V0212Logic.switchScale(V0212Logic.SWITCH_NORMAL), 0.01f)
        // 采样点不在圆钮覆盖区内（开采左、关采右）
        val (onX, _) = V0212Logic.trackSamplePointDp(true)
        val (offX, _) = V0212Logic.trackSamplePointDp(false)
        assertTrue(onX < V0212Logic.TRACK_WIDTH_DP -
            V0212Logic.THUMB_DIAMETER_DP)
        assertTrue(offX > V0212Logic.THUMB_DIAMETER_DP)
    }

    @Test
    fun autoLatencyDecisionMatrix() {
        val sig = V0212Logic.latencySignature(
            true, "a", "cn", "us", "AUTO", true)
        // 没开不测、正在测不重复（force 也一样）
        assertFalse(V0212Logic.shouldAutoMeasure(
            false, false, sig, null, 0, 100_000, force = true))
        assertFalse(V0212Logic.shouldAutoMeasure(
            true, true, sig, null, 0, 100_000, force = true))
        // 内核就绪 force：开着就测（开关刚打开/配置刚变）
        assertTrue(V0212Logic.shouldAutoMeasure(
            true, false, sig, sig, 99_000, 100_000, force = true))
        // 进代理页：从未测过测；刚测过同签名不测；过期测
        assertTrue(V0212Logic.shouldAutoMeasure(
            true, false, sig, null, 0, 100_000, force = false))
        assertFalse(V0212Logic.shouldAutoMeasure(
            true, false, sig, sig, 99_000, 100_000, force = false))
        assertTrue(V0212Logic.shouldAutoMeasure(
            true, false, sig, sig, 0,
            V0212Logic.AUTO_LATENCY_MIN_INTERVAL_MS, force = false))
        // 签名刚变但内核未就绪：进页不抢测（等就绪 force）
        val sig2 = V0212Logic.latencySignature(
            true, "b", "cn", "us", "AUTO", true)
        assertFalse(V0212Logic.shouldAutoMeasure(
            true, false, sig2, sig, 99_000, 100_000, force = false))
        assertTrue(V0212Logic.shouldAutoMeasure(
            true, false, sig2, sig, 99_000, 100_000, force = true))
    }

    @Test
    fun latencySignatureChangesWithConfig() {
        val base = V0212Logic.latencySignature(
            true, "a", "cn", "us", "AUTO", false)
        assertEquals(base, V0212Logic.latencySignature(
            true, "a", "cn", "us", "AUTO", false))
        assertTrue(base != V0212Logic.latencySignature(
            false, "a", "cn", "us", "AUTO", false))
        assertTrue(base != V0212Logic.latencySignature(
            true, "b", "cn", "us", "AUTO", false))
        assertTrue(base != V0212Logic.latencySignature(
            true, "a", "cn2", "us", "AUTO", false))
        assertTrue(base != V0212Logic.latencySignature(
            true, "a", "cn", "us2", "AUTO", false))
        assertTrue(base != V0212Logic.latencySignature(
            true, "a", "cn", "us", "GLOBAL", false))
        assertTrue(base != V0212Logic.latencySignature(
            true, "a", "cn", "us", "AUTO", true))
    }

    @Test
    fun sourceWiringSolidSwitchAndAutoLatency() {
        val main = listOf(
            File("app/src/main/java/com/diga/gecko/MainActivity.java"),
            File(System.getProperty("user.home"),
                "workspace/diga-gecko/app/src/main/java/com/diga/gecko/" +
                    "MainActivity.java"),
        ).firstOrNull { it.exists() }?.readText() ?: return
        assertTrue(main.contains("VERSION = \"0.2.28\""))
        // 自绘实心轨道/圆钮，不再给系统半透明轨道染色
        assertTrue(main.contains("solidSwitchTrack"))
        assertTrue(main.contains("solidSwitchThumb"))
        assertTrue(main.contains("setTrackDrawable"))
        assertTrue(main.contains("setThumbDrawable"))
        assertFalse(main.contains("setTrackTintList(new"))
        assertFalse(main.contains("setThumbTintList(new"))
        // 链式开关种类接线（v0.2.28 开启实心蓝）
        assertTrue(main.contains("V0212Logic.SWITCH_CHAIN"))
        assertTrue(main.contains("themeChainSwitch"))
        // 延迟自动测两个触发点：进代理页 + 内核就绪
        assertTrue(main.contains("maybeAutoMeasureLatency(false)"))
        assertTrue(main.contains("maybeAutoMeasureLatency(true)"))
        assertTrue(main.contains("shouldAutoMeasure"))
    }
}
