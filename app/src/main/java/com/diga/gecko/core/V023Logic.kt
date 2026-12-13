package com.diga.gecko.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * v0.2.3 纯逻辑：深色模式显式角色调色板、主页代理节点信息、耗电参数。
 *
 * v0.2.2 深色根因：applyTheme 在 onCreate 里对「已按当前模式建好」的
 * View 树无条件遍历换色，且旧 remapColor 按颜色值反推角色——白色既是
 * 浅色背景又是深色文字、黑色既是浅色文字又是深色背景、E5E5EA 既是
 * 浅色分隔线又是深色图标色，映射不幂等，一跑就翻转（浅色下输入框
 * 黑底、设置标题白字白底）。v0.2.3 改显式角色注册：每个 View 建时
 * 登记角色，切换时按角色直接赋当前模式颜色，重复调用结果不变。
 */
object V023Logic {

    // 主题角色（MainActivity 注册表用）
    const val ROLE_BG = 1
    const val ROLE_FG = 2
    const val ROLE_MUTED = 3
    const val ROLE_DIVIDER = 4
    const val ROLE_FIELD = 5
    const val ROLE_ACCENT = 6
    const val ROLE_ICON = 7
    const val ROLE_GRAY_BAR = 8
    const val ROLE_WHITE = 9
    const val ROLE_TRANSPARENT = 10

    /** 角色在指定模式下的颜色（调色板沿用 V022Logic）。 */
    fun roleColor(role: Int, dark: Boolean): Int = when (role) {
        ROLE_BG -> V022Logic.bgColor(dark)
        ROLE_FG -> V022Logic.fgColor(dark)
        ROLE_MUTED -> V022Logic.mutedColor(dark)
        ROLE_DIVIDER -> V022Logic.dividerColor(dark)
        ROLE_FIELD -> V022Logic.fieldColor(dark)
        ROLE_ACCENT -> V022Logic.accentColor(dark)
        ROLE_ICON -> V022Logic.iconColor(dark)
        ROLE_GRAY_BAR -> V022Logic.grayBarColor(dark)
        ROLE_WHITE -> 0xFFFFFFFF.toInt()
        ROLE_TRANSPARENT -> 0x00000000
        else -> V022Logic.fgColor(dark)
    }

    /** WCAG 相对亮度对比度（1..21），调色板可读性断言用。 */
    fun contrastRatio(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun luminance(color: Int): Double {
        fun channel(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = channel((color shr 16) and 0xFF)
        val g = channel((color shr 8) and 0xFF)
        val b = channel(color and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /**
     * 主页代理行信息（无开关）：当前连接节点名 + 状态。
     * 浏览器开优先显示浏览器侧节点；只开系统显示系统侧（接管）；
     * 都关显示未连接（有已选节点时带节点名）。
     * 返回 (主文案, 是否已连接)。
     */
    fun homeProxyInfo(
        browserOn: Boolean,
        systemOn: Boolean,
        browserNodeName: String?,
        systemNodeName: String?,
    ): Pair<String, Boolean> = when {
        browserOn -> (browserNodeName?.takeIf { it.isNotEmpty() } ?: "未选节点") to true
        systemOn -> (systemNodeName?.takeIf { it.isNotEmpty() } ?: "未选节点") to true
        else -> {
            val name = browserNodeName?.takeIf { it.isNotEmpty() }
            (if (name != null) "未连接 · $name" else "未连接") to false
        }
    }

    // 耗电参数
    /** 系统代理被顶掉轮询间隔：1.5s → 5s，且只在前台跑（onPause 停）。 */
    const val REVOKE_POLL_MS = 5000L

    /** 历史记录落盘去抖：页面多次 location/title 变化合并成一次写盘。 */
    const val HISTORY_SAVE_DEBOUNCE_MS = 3000L

    /** vpn 悬浮小长方形尺寸（dp）。 */
    const val VPN_FAB_WIDTH_DP = 52
    const val VPN_FAB_HEIGHT_DP = 30
    const val VPN_FAB_CORNER_DP = 8
}
