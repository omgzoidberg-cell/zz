package com.diga.gecko.core

import kotlin.math.max
import kotlin.math.min

/**
 * v0.2.16 纯逻辑：扫码页去字、设置清理、主页拖动排序、
 * 切后台回来网页区黑屏修复。
 */
object V0216Logic {

    // ------------------------------------------------ 扫码页

    /** 扫码页顶部提示字：去掉，只留取景画面。 */
    const val QR_HINT_VISIBLE = false

    /** 扫码页底部按钮离底距离 dp：往上放，不贴底/避导航栏。 */
    const val QR_BUTTON_BOTTOM_MARGIN_DP = 64

    /** 扫码页消息气泡离底距离 dp（在按钮上方）。 */
    const val QR_MESSAGE_BOTTOM_MARGIN_DP = 150

    // ------------------------------------------------ 设置清理

    /** 设置页不再出现的入口（日志后台保留，长按版本号调取）。 */
    val SETTINGS_REMOVED_ENTRIES = listOf("日志", "上传自测")

    fun settingsShowsEntry(title: String): Boolean =
        title !in SETTINGS_REMOVED_ENTRIES

    // ------------------------------------------------ 主页拖动排序

    const val HOME_GRID_COLUMNS = 4

    /** 拖动判定：位移超过阈值才算拖动（原地松手=编辑菜单）。 */
    const val DRAG_SLOP_PX = 24

    fun isDragMove(dx: Float, dy: Float): Boolean =
        max(kotlin.math.abs(dx), kotlin.math.abs(dy)) > DRAG_SLOP_PX

    /**
     * 由手指在网格内的坐标算目标下标：列按网格宽均分，
     * 行按格高，夹在 [0, count-1]；count<=0 返回 -1。
     */
    fun dragTargetIndex(
        xInGrid: Float,
        yInGrid: Float,
        gridWidthPx: Int,
        cellHeightPx: Int,
        count: Int,
        columns: Int = HOME_GRID_COLUMNS,
    ): Int {
        if (count <= 0 || gridWidthPx <= 0 || cellHeightPx <= 0) return -1
        val colWidth = gridWidthPx.toFloat() / max(1, columns)
        val col = (xInGrid / colWidth).toInt().coerceIn(0, max(0, columns - 1))
        val row = max(0, (yInGrid / cellHeightPx).toInt())
        return min(count - 1, row * columns + col)
    }

    /** 把 from 处元素移到 to 处，其余相对顺序不变；越界原样返回。 */
    fun <T> moveItem(items: List<T>, from: Int, to: Int): List<T> {
        if (from !in items.indices || to !in items.indices || from == to) {
            return items
        }
        val next = items.toMutableList()
        val item = next.removeAt(from)
        next.add(to, item)
        return next
    }

    // ------------------------------------------------ 回前台黑屏修复

    /** 后台停留超过此时长，回前台强制重挂 surface。 */
    const val RESUME_SURFACE_MS = 30_000L

    /** 重挂后等这么久仍无新绘制，才自动 reload 兜底。 */
    const val RESUME_RELOAD_CHECK_MS = 1_800L

    enum class ResumeAction {
        /** 主页/无会话/短暂切回：不动页面状态。 */
        NONE,

        /** 重新绑定 session + 请求新 surface + 重绘，不刷新。 */
        REATTACH_SURFACE,

        /** session 已关/丢失：重建并加载当前网址。 */
        RELOAD_PAGE,
    }

    /**
     * 回前台恢复判定：
     * - 当前是主页或没有网页会话：NONE（主页是原生层不会黑）。
     * - session 已关闭或 GeckoView 上挂的不是当前 session：RELOAD
     *   方向先重绑；session 本身没了只能重建加载。
     * - 后台停留久（surface 大概率已被系统回收）：REATTACH。
     * - 短暂切回且绑定正常：NONE，不刷新不丢状态。
     */
    fun resumeAction(
        home: Boolean,
        hasSession: Boolean,
        sessionOpen: Boolean,
        viewBoundToCurrent: Boolean,
        backgroundMs: Long,
    ): ResumeAction = when {
        home -> ResumeAction.NONE
        !hasSession || !sessionOpen -> ResumeAction.RELOAD_PAGE
        !viewBoundToCurrent -> ResumeAction.REATTACH_SURFACE
        backgroundMs >= RESUME_SURFACE_MS -> ResumeAction.REATTACH_SURFACE
        else -> ResumeAction.NONE
    }

    /**
     * 帧是否全黑：采样像素中近黑（RGB 各 <=8，含全透明）
     * 占比 >=98% 才算黑屏。深色网页背景通常不是纯黑，
     * 不会误判；采样为空不算（拿不到证据不刷新）。
     */
    fun isBlackFrame(samples: IntArray): Boolean {
        if (samples.isEmpty()) return false
        var black = 0
        for (px in samples) {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            if (r <= 8 && g <= 8 && b <= 8) black++
        }
        return black.toDouble() / samples.size >= 0.98
    }

    /**
     * 重挂后兜底 reload 判定：截图采样确认为全黑帧、仍停在
     * 同一标签同一网址、且在前台，才 reload；否则绝不刷新。
     */
    fun shouldFallbackReload(
        blackFrame: Boolean,
        sameTabAndUrl: Boolean,
        foreground: Boolean,
    ): Boolean = foreground && sameTabAndUrl && blackFrame
}
