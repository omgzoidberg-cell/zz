package com.diga.gecko

import com.diga.gecko.core.V0214Logic
import com.diga.gecko.core.V0215Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File

class V0215LogicTest {

    private fun mainSrc(): String = listOf(
        File("app/src/main/java/com/diga/gecko/MainActivity.java"),
        File(
            System.getProperty("user.home"),
            "workspace/diga-gecko/app/src/main/java/com/diga/gecko/MainActivity.java",
        ),
    ).firstOrNull { it.exists() }?.readText() ?: ""

    @Test
    fun tabChipTitleAndWidth() {
        assertEquals(
            "主页",
            V0215Logic.tabChipTitle(true, false, "Google", "https://x"),
        )
        assertEquals(
            "无痕 · 主页",
            V0215Logic.tabChipTitle(true, true, "", ""),
        )
        assertEquals(
            "Example",
            V0215Logic.tabChipTitle(false, false, " Example ", "https://e.com"),
        )
        assertEquals(
            "e.com",
            V0215Logic.tabChipTitle(false, false, "", "https://e.com/a?b=1"),
        )
        // chip 宽度夹在上下限，窄屏多标签靠横向滑动不顶出
        assertEquals(
            V0215Logic.TAB_CHIP_MIN_DP, V0215Logic.tabChipWidthDp(0),
        )
        assertEquals(
            V0215Logic.TAB_CHIP_MAX_DP, V0215Logic.tabChipWidthDp(100),
        )
        assertTrue(V0215Logic.tabChipWidthDp(10) in
            V0215Logic.TAB_CHIP_MIN_DP..V0215Logic.TAB_CHIP_MAX_DP)
        assertEquals(5, V0215Logic.BOTTOM_ICON_COUNT)
    }

    @Test
    fun tabTapAndReveal() {
        assertEquals(
            V0215Logic.TabTapAction.OPEN_ADDRESS,
            V0215Logic.tabTapAction(2, 2),
        )
        assertEquals(
            V0215Logic.TabTapAction.SWITCH,
            V0215Logic.tabTapAction(1, 2),
        )
        // 已可见不动
        assertEquals(100, V0215Logic.scrollToReveal(150, 100, 400, 100, 8))
        // 右出界贴右
        assertEquals(308, V0215Logic.scrollToReveal(500, 200, 400, 0, 8))
        // 左出界贴左且不为负
        assertEquals(42, V0215Logic.scrollToReveal(50, 100, 400, 300, 8))
        assertEquals(0, V0215Logic.scrollToReveal(0, 100, 400, 300, 8))
    }

    @Test
    fun addressPopupLogic() {
        assertEquals("", V0215Logic.addressInitialText(true, "https://e.com"))
        assertEquals(
            "https://e.com",
            V0215Logic.addressInitialText(false, "https://e.com"),
        )
        assertTrue(
            V0215Logic.securityLabel(false, "https://e.com")
                .contains("安全"),
        )
        assertTrue(
            V0215Logic.securityLabel(false, "http://e.com")
                .contains("未加密"),
        )
        assertEquals("", V0215Logic.securityLabel(true, "https://e.com"))
        assertTrue(V0215Logic.backClosesAddress(true))
        assertFalse(V0215Logic.backClosesAddress(false))
    }

    @Test
    fun wallpaperFullscreenMarginsAndChrome() {
        val m = V0215Logic.wallpaperMargins(0, 80, 0, 60)
        assertEquals(0, m[0]); assertEquals(-80, m[1])
        assertEquals(0, m[2]); assertEquals(-60, m[3])
        // 仅主页+壁纸+浏览器页半透明；网页页/关壁纸不透明
        assertTrue(V0215Logic.chromeTranslucent(true, true, true))
        assertFalse(V0215Logic.chromeTranslucent(true, false, true))
        assertFalse(V0215Logic.chromeTranslucent(false, true, true))
        assertFalse(V0215Logic.chromeTranslucent(true, true, false))
        assertTrue(V0215Logic.wallpaperSettingsOnHomeOnly())
    }

    @Test
    fun chromeContrastPixelSample() {
        // 栏白字在纯白/纯黑壁纸最坏情况下对比度 >= 4.5
        assertTrue(
            V0215Logic.contrastOnWallpaper(
                V0215Logic.chromeGlassTextColor(), 0xFFFFFFFF.toInt(),
            ) >= 4.5,
        )
        assertTrue(
            V0215Logic.contrastOnWallpaper(
                V0215Logic.chromeGlassTextColor(), 0xFF000000.toInt(),
            ) >= 4.5,
        )
        assertTrue(V0215Logic.worstChipContrast(true) >= 4.5)
        assertTrue(V0215Logic.worstChipContrast(false) >= 4.5)
        // 像素级：白壁纸+遮罩+半透明栏叠加采样，确实压暗
        val img = BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = java.awt.Color(255, 255, 255); g.fillRect(0, 0, 10, 10)
        g.color = java.awt.Color(0, 0, 0, V0214Logic.WALLPAPER_SCRIM_ALPHA)
        g.fillRect(0, 0, 10, 10)
        val bar = V0215Logic.chromeGlassColor()
        g.color = java.awt.Color(
            (bar shr 16) and 0xFF, (bar shr 8) and 0xFF, bar and 0xFF,
            (bar ushr 24) and 0xFF,
        )
        g.fillRect(0, 0, 10, 10)
        g.dispose()
        val gray = (img.getRGB(5, 5) shr 16) and 0xFF
        assertTrue("bar gray=$gray", gray in 55..80)
        // 纯色模式 chip 深浅文字可读
        for (dark in listOf(false, true)) {
            val bg = if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            val chip = V0214Logic.compositeOver(
                V0215Logic.chipColor(true, false, dark), bg,
            )
            assertTrue(
                V0214Logic.contrastRatio(
                    V0215Logic.chipTextColor(true, false, dark), chip,
                ) >= 4.5,
            )
        }
    }

    @Test
    fun wallpaperToastWording() {
        // 手动成功/失败明确提示，失败保留上一张
        assertEquals("壁纸已更换", V0215Logic.wallpaperToast(true, true, null))
        assertEquals(
            "壁纸更换失败：网络问题，已保留上一张",
            V0215Logic.wallpaperToast(true, false, "网络问题"),
        )
        assertEquals(
            "壁纸更换失败，已保留上一张",
            V0215Logic.wallpaperToast(true, false, null),
        )
        // 每日自动轮换不弹窗
        assertNull(V0215Logic.wallpaperToast(false, true, null))
        assertNull(V0215Logic.wallpaperToast(false, false, "网络问题"))
        val src = mainSrc()
        assertTrue(src.contains("wallpaperToast("))
        assertTrue(src.contains("refreshWallpaper(false, true)"))
    }

    @Test
    fun sourceWiring() {
        val src = mainSrc()
        assertTrue(src.contains("refreshTabStrip()"))
        assertTrue(src.contains("showAddressOverlay()"))
        assertTrue(src.contains("hideAddressOverlay()"))
        assertTrue(src.contains("showWallpaperMenu()"))
        assertTrue(src.contains("applyChromeStyle()"))
        assertTrue(src.contains("applyWallpaperMargins()"))
        assertTrue(src.contains("\"0.2.16\""))
        // 底部不再有多标签图标，设置页不再有壁纸开关行
        assertFalse(src.contains("bottomIcon(\"▢\""))
        assertFalse(src.contains("viaSwitchRow(\"主页壁纸\""))
        // 主页大搜索框保留
        assertTrue(src.contains("搜索或输入网址"))
    }
}
