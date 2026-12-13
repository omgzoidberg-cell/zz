package com.diga.gecko

import com.diga.gecko.core.V022Logic
import com.diga.gecko.core.V023Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V023LogicTest {

    /** 角色色在两种模式下都必须与背景拉开对比（标题/值/图标可见）。 */
    @Test
    fun paletteContrastBothModes() {
        for (dark in listOf(false, true)) {
            val bg = V023Logic.roleColor(V023Logic.ROLE_BG, dark)
            val field = V023Logic.roleColor(V023Logic.ROLE_FIELD, dark)
            // 正文/标题：高对比
            assertTrue(
                "fg/bg dark=$dark",
                V023Logic.contrastRatio(
                    V023Logic.roleColor(V023Logic.ROLE_FG, dark), bg) >= 7.0)
            // 输入框文字（fg on field）
            assertTrue(
                "fg/field dark=$dark",
                V023Logic.contrastRatio(
                    V023Logic.roleColor(V023Logic.ROLE_FG, dark), field) >= 7.0)
            // 次要文字/值/箭头：至少 3:1
            assertTrue(
                "muted/bg dark=$dark",
                V023Logic.contrastRatio(
                    V023Logic.roleColor(V023Logic.ROLE_MUTED, dark), bg) >= 3.0)
            // 底部图标
            assertTrue(
                "icon/bg dark=$dark",
                V023Logic.contrastRatio(
                    V023Logic.roleColor(V023Logic.ROLE_ICON, dark), bg) >= 3.0)
            // 强调色链接/按钮字
            assertTrue(
                "accent/bg dark=$dark",
                V023Logic.contrastRatio(
                    V023Logic.roleColor(V023Logic.ROLE_ACCENT, dark), bg) >= 3.0)
            // 选中模式钮白字 on accent
            assertTrue(
                "white/accent dark=$dark",
                V023Logic.contrastRatio(
                    V023Logic.roleColor(V023Logic.ROLE_WHITE, dark),
                    V023Logic.roleColor(V023Logic.ROLE_ACCENT, dark)) >= 3.0)
        }
    }

    /** 浅色完全恢复原样：白底黑字、输入框浅灰（v0.2.2 截图黑底不复现）。 */
    @Test
    fun lightPaletteRestored() {
        assertEquals(0xFFFFFFFF.toInt(),
            V023Logic.roleColor(V023Logic.ROLE_BG, false))
        assertEquals(0xFF000000.toInt(),
            V023Logic.roleColor(V023Logic.ROLE_FG, false))
        assertEquals(0xFFF2F2F7.toInt(),
            V023Logic.roleColor(V023Logic.ROLE_FIELD, false))
        // 深色：黑底白字、输入框深灰
        assertEquals(0xFF000000.toInt(),
            V023Logic.roleColor(V023Logic.ROLE_BG, true))
        assertEquals(0xFFFFFFFF.toInt(),
            V023Logic.roleColor(V023Logic.ROLE_FG, true))
        assertEquals(0xFF1C1C1E.toInt(),
            V023Logic.roleColor(V023Logic.ROLE_FIELD, true))
        // 角色色与 V022 调色板一致
        assertEquals(V022Logic.mutedColor(true),
            V023Logic.roleColor(V023Logic.ROLE_MUTED, true))
        assertEquals(V022Logic.iconColor(false),
            V023Logic.roleColor(V023Logic.ROLE_ICON, false))
    }

    /** 主页代理行：连接时显示当前节点，未连接明确标注。 */
    @Test
    fun homeProxyInfo() {
        assertEquals("新加坡" to true,
            V023Logic.homeProxyInfo(true, false, "新加坡", "香港"))
        assertEquals("香港" to true,
            V023Logic.homeProxyInfo(false, true, "新加坡", "香港"))
        assertEquals("新加坡" to true,
            V023Logic.homeProxyInfo(true, true, "新加坡", "香港"))
        assertEquals("未连接 · 新加坡" to false,
            V023Logic.homeProxyInfo(false, false, "新加坡", "香港"))
        assertEquals("未连接" to false,
            V023Logic.homeProxyInfo(false, false, null, null))
        assertEquals("未选节点" to true,
            V023Logic.homeProxyInfo(true, false, null, null))
    }

    /** 耗电参数：轮询放宽、历史落盘去抖、vpn 长方形尺寸。 */
    @Test
    fun batteryParams() {
        assertTrue(V023Logic.REVOKE_POLL_MS >= 5000L)
        assertTrue(V023Logic.HISTORY_SAVE_DEBOUNCE_MS >= 2000L)
        assertTrue(V023Logic.VPN_FAB_WIDTH_DP > V023Logic.VPN_FAB_HEIGHT_DP)
        assertFalse(V023Logic.VPN_FAB_CORNER_DP >= V023Logic.VPN_FAB_HEIGHT_DP / 2)
    }
}
