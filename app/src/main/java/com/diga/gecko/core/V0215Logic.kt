package com.diga.gecko.core

import kotlin.math.max
import kotlin.math.min

/**
 * v0.2.15 纯逻辑：界面大改四件。
 *
 * 1. 壁纸铺满全屏：壁纸层移到 root 并以负 margin 盖住状态栏/
 *    导航栏区域（insets 仍给内容让位，不重演上下重叠）；主页
 *    壁纸时顶部标签栏/底部栏半透明压在壁纸上，关壁纸或网页页
 *    回到不透明主题栏。
 * 2. 壁纸设置搬到主页入口，设置页不再重复。
 * 3. iPad Safari 式顶部标签栏：横向滑动、当前高亮、关闭叉、
 *    末尾新建 +；底部去掉多标签图标只剩 5 个。
 * 4. 去掉常驻地址栏：点当前标签弹出地址/搜索输入（带收藏星、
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

    // ------------------------------------------------ 壁纸全屏与栏样式

    /**
     * 壁纸层负 margin（px）：抵消 root 的 insets padding，
     * 使壁纸盖住状态栏/导航栏区域；内容仍被 insets 让位。
     * 返回 [left, top, right, bottom]（均为负值或 0）。
     */
    fun wallpaperMargins(
        insetLeft: Int,
        insetTop: Int,
        insetRight: Int,
        insetBottom: Int,
    ): IntArray = intArrayOf(
        -max(0, insetLeft), -max(0, insetTop),
        -max(0, insetRight), -max(0, insetBottom),
    )

    /**
     * 顶部/底部栏是否半透明压壁纸：仅主页 + 壁纸显示 +
     * 浏览器页可见时；网页页、列表页、关壁纸一律不透明。
     */
    fun chromeTranslucent(
        wallpaperActive: Boolean,
        home: Boolean,
        browserVisible: Boolean,
    ): Boolean = wallpaperActive && home && browserVisible

    /** 半透明栏底色：深色玻璃（壁纸已有 60% 遮罩，再叠一层）。 */
    fun chromeGlassColor(): Int = 0x59000000

    /** 半透明栏上的文字/图标色：白（配遮罩对比度达标，见测试）。 */
    fun chromeGlassTextColor(): Int = 0xFFFFFFFF.toInt()

    /** 当前标签 chip 在壁纸上的底色：白 28% 高亮。 */
    fun activeChipGlassColor(): Int = 0x47FFFFFF

    /** 非当前标签 chip 在壁纸上的底色：黑 25%。 */
    fun inactiveChipGlassColor(): Int = 0x40000000

    /** 标签 chip 底色（纯色模式）：当前用字段色、非当前透明。 */
    fun chipColor(
        active: Boolean,
        translucent: Boolean,
        dark: Boolean,
    ): Int = when {
        translucent && active -> activeChipGlassColor()
        translucent -> inactiveChipGlassColor()
        active -> if (dark) 0xFF2C2C2E.toInt() else 0xFFE5E5EA.toInt()
        else -> 0x00000000
    }

    /** 标签 chip 文字色。 */
    fun chipTextColor(
        active: Boolean,
        translucent: Boolean,
        dark: Boolean,
    ): Int = when {
        translucent -> chromeGlassTextColor()
        active -> if (dark) 0xFFFFFFFF.toInt() else 0xFF1C1C1E.toInt()
        else -> if (dark) 0xFFAEAEB2.toInt() else 0xFF636366.toInt()
    }

    /**
     * 壁纸更换提示文案：手动操作（换一张/相册/恢复每日/开启）
     * 成功「壁纸已更换」、失败「壁纸更换失败」带简短原因；
     * 每日自动轮换不弹窗（返回 null，只记日志）。
     */
    fun wallpaperToast(
        notifyUser: Boolean,
        success: Boolean,
        reason: String?,
    ): String? {
        if (!notifyUser) return null
        if (success) return "壁纸已更换"
        val r = reason?.trim()?.take(30)
        return if (r.isNullOrEmpty()) "壁纸更换失败，已保留上一张"
        else "壁纸更换失败：$r，已保留上一张"
    }

    /** 壁纸设置入口位置：只在主页，设置页不重复。 */
    fun wallpaperSettingsOnHomeOnly(): Boolean = true

    /** 对比度（复用 v0.2.14 的 WCAG 计算，测试采样用）。 */
    fun contrastOnWallpaper(fg: Int, wallpaper: Int): Double {
        val scrimmed = V0214Logic.compositeOver(
            V0214Logic.wallpaperScrimColor(), wallpaper,
        )
        val bar = V0214Logic.compositeOver(chromeGlassColor(), scrimmed)
        return V0214Logic.contrastRatio(fg, bar)
    }

    /** chip 文字在壁纸栏上的最坏对比度（纯白/纯黑壁纸取小）。 */
    fun worstChipContrast(active: Boolean): Double {
        val fg = chipTextColor(active, translucent = true, dark = false)
        return min(
            contrastOnWallpaper(fg, 0xFFFFFFFF.toInt()),
            contrastOnWallpaper(fg, 0xFF000000.toInt()),
        )
    }
}
