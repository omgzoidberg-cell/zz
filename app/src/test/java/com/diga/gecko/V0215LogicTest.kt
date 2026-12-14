package com.diga.gecko

import com.diga.gecko.core.V0214Logic
import com.diga.gecko.core.V0215Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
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
    fun chipContrastOnSolidTheme() {
        // 纯色主题（v0.2.26 壁纸移除）：chip 文字在深/浅底
        // 与当前/非当前 chip 底上对比度 >= 4.5
        for (dark in listOf(false, true)) {
            val bg = if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            for (active in listOf(true, false)) {
                val chip = V0214Logic.compositeOver(
                    V0215Logic.chipColor(active, dark), bg,
                )
                assertTrue(
                    "dark=$dark active=$active",
                    V0214Logic.contrastRatio(
                        V0215Logic.chipTextColor(active, dark), chip,
                    ) >= 4.5,
                )
            }
        }
    }

    @Test
    fun sourceWiring() {
        val src = mainSrc()
        assertTrue(src.contains("refreshTabStrip()"))
        assertTrue(src.contains("showAddressOverlay()"))
        assertTrue(src.contains("hideAddressOverlay()"))
        // v0.2.26 无壁纸入口/全屏层，栏回纯色
        assertFalse(src.contains("showWallpaperMenu"))
        assertFalse(src.contains("applyWallpaperMargins"))
        assertFalse(src.contains("wallpaperView"))
        assertTrue(src.contains("applyChromeStyle()"))
        assertTrue(src.contains("\"0.2.27\""))
        // 底部不再有多标签图标，主页/设置都无壁纸入口
        assertFalse(src.contains("bottomIcon(\"▢\""))
        assertFalse(src.contains("viaSwitchRow(\"主页壁纸\""))
        assertFalse(src.contains("\"壁纸\""))
        // 主页大搜索框保留
        assertTrue(src.contains("搜索或输入网址"))
    }
}
