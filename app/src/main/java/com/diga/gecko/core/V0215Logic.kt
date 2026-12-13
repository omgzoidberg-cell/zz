package com.diga.gecko.core

import kotlin.math.max

/**
 * v0.2.15 纯逻辑：界面大改（壁纸全屏与主页壁纸入口已于
 * v0.2.26 移除，主页与顶/底栏回不透明纯色主题）。
 *
 * 1. iPad Safari 式顶部标签栏：横向滑动、当前高亮、关闭叉、
 *    末尾新建 +；底部去掉多标签图标只剩 5 个。
 * 2. 去掉常驻地址栏：点当前标签弹出地址/搜索输入（带收藏星、
 *    安全标识、历史建议），点空白/返回收起；主页大搜索框保留。
 */
object V0215Logic {

    // ------------------------------------------------ 标签栏几何

    /** 标签栏高度 dp（不含状态栏 insets）。 */
    const val TAB_BAR_HEIGHT_DP = 44

    /** 单个标签 chip 最小/最大宽度 dp，标题超长省略。 */
    const val TAB_CHIP_MIN_DP = 96
    const val TAB_CHIP_MAX_DP = 180

    /** 底部栏图标数：后退/前进/主页/+/设置（多标签图标去掉）。 */
    const val BOTTOM_ICON_COUNT = 5

    /** 标签 chip 宽度：按标题长度估算并夹在 [min,max]，窄屏不顶出。 */
    fun tabChipWidthDp(titleLength: Int): Int {
        val estimated = 56 + titleLength * 8
        return estimated.coerceIn(TAB_CHIP_MIN_DP, TAB_CHIP_MAX_DP)
    }

    /** 标签标题：主页显示「主页」，无痕加标识，空标题用域名兜底。 */
    fun tabChipTitle(
        home: Boolean,
        incognito: Boolean,
        title: String?,
        url: String?,
    ): String {
        val base = when {
            home -> "主页"
            !title.isNullOrBlank() -> title.trim()
            !url.isNullOrBlank() -> hostOf(url)
            else -> "新标签"
        }
        return if (incognito) "无痕 · $base" else base
    }

    fun hostOf(url: String): String {
        val noScheme = url.substringAfter("://", url)
        val host = noScheme.substringBefore("/").substringBefore("?")
            .substringBefore(":")
        return host.ifBlank { url }
    }

    /** 点标签的动作：点当前标签弹地址输入，点别的切换。 */
    enum class TabTapAction { SWITCH, OPEN_ADDRESS }

    fun tabTapAction(tappedIndex: Int, activeIndex: Int): TabTapAction =
        if (tappedIndex == activeIndex) TabTapAction.OPEN_ADDRESS
        else TabTapAction.SWITCH

    /**
     * 当前标签滚入可见区的目标 scrollX：已可见不动，
     * 左出界贴左、右出界贴右（留 8dp 余量），结果不为负。
     */
    fun scrollToReveal(
        chipLeft: Int,
        chipWidth: Int,
        viewportWidth: Int,
        currentScrollX: Int,
        marginPx: Int,
    ): Int {
        if (viewportWidth <= 0 || chipWidth <= 0) return currentScrollX
        val chipRight = chipLeft + chipWidth
        val viewLeft = currentScrollX
        val viewRight = currentScrollX + viewportWidth
        return when {
            chipLeft - marginPx < viewLeft ->
                max(0, chipLeft - marginPx)
            chipRight + marginPx > viewRight ->
                max(0, chipRight + marginPx - viewportWidth)
            else -> currentScrollX
        }
    }

    // ------------------------------------------------ 地址弹出

    /** 地址输入初始文本：主页为空（搜索），网页为当前网址。 */
    fun addressInitialText(home: Boolean, url: String?): String =
        if (home) "" else (url ?: "")

    /** 安全标识文案：https 锁、http 明示、主页/其他不显示。 */
    fun securityLabel(home: Boolean, url: String?): String = when {
        home || url.isNullOrBlank() -> ""
        url.startsWith("https://") -> "🔒 安全连接"
        url.startsWith("http://") -> "⚠ 未加密连接"
        else -> ""
    }

    /** 地址弹出层是否应拦截返回键收起（打开时先收层不退页）。 */
    fun backClosesAddress(addressOpen: Boolean): Boolean = addressOpen

    // ------------------------------------------------ 标签 chip 纯色样式

    /** 标签 chip 底色（纯色主题）：当前用字段色、非当前透明。 */
    fun chipColor(
        active: Boolean,
        dark: Boolean,
    ): Int = when {
        active -> if (dark) 0xFF2C2C2E.toInt() else 0xFFE5E5EA.toInt()
        else -> 0x00000000
    }

    /** 标签 chip 文字色（纯色主题，深浅对比度达标见测试）。 */
    fun chipTextColor(
        active: Boolean,
        dark: Boolean,
    ): Int = when {
        active -> if (dark) 0xFFFFFFFF.toInt() else 0xFF1C1C1E.toInt()
        else -> if (dark) 0xFFAEAEB2.toInt() else 0xFF636366.toInt()
    }
}
