package com.diga.gecko.core

/**
 * v0.2.2 纯逻辑：标签数角标、下载取消/删除判定、favicon 失败退避、
 * 深色调色板。界面与 IO 在 MainActivity，这里只放可单测的规则。
 */
object V022Logic {

    /** 多标签小正方形里的数字：1~99 原样，超过显示 99+。 */
    fun tabCountLabel(count: Int): String = when {
        count <= 0 -> "1"
        count > 99 -> "99+"
        else -> count.toString()
    }

    /** 进行中的下载可取消；已完成/失败的只能删除记录。 */
    fun canCancelDownload(status: String?): Boolean = status == "RUNNING"

    /** 任何状态都可删除（进行中删除 = 先取消再删）。 */
    fun canDeleteDownload(status: String?): Boolean = !status.isNullOrEmpty()

    /** 取消后线程抛出的错误文案统一判定，避免误报「下载失败」。 */
    fun isCancelledError(message: String?): Boolean =
        message != null && message.contains("已取消")

    /**
     * favicon 抓取失败退避：失败后 30 分钟内不再重试同一主机，
     * 避免每次刷新主页都对连不上的站点发请求。
     */
    fun faviconRetryAllowed(lastFailAt: Long, now: Long): Boolean =
        lastFailAt <= 0 || now - lastFailAt >= 30L * 60 * 1000

    /** favicon 磁盘缓存文件名（按主机名，非法字符替换）。 */
    fun faviconCacheFileName(host: String): String =
        host.lowercase().replace(Regex("[^a-z0-9.-]"), "_") + ".png"

    // 深色调色板（浅色保持原白底/Safari 淡蓝）
    fun bgColor(dark: Boolean): Int = if (dark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    fun fgColor(dark: Boolean): Int = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    fun mutedColor(dark: Boolean): Int = if (dark) 0xFF98989F.toInt() else 0xFF8E8E93.toInt()
    fun dividerColor(dark: Boolean): Int = if (dark) 0xFF38383A.toInt() else 0xFFE5E5EA.toInt()
    fun fieldColor(dark: Boolean): Int = if (dark) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()
    fun accentColor(dark: Boolean): Int = if (dark) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()
    fun iconColor(dark: Boolean): Int = if (dark) 0xFFE5E5EA.toInt() else 0xFF3A3A3C.toInt()
    /** 代理页功能区灰条（比细分隔线更明显的一块灰）。 */
    fun grayBarColor(dark: Boolean): Int = if (dark) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()

    /**
     * 深浅切换时已有 View 的颜色映射（遍历换色用）：
     * 返回新模式下应换成的颜色，非调色板颜色返回 null（不改）。
     */
    fun remapColor(color: Int, toDark: Boolean): Int? {
        val pairs = listOf(
            bgColor(false) to bgColor(true),
            fgColor(false) to fgColor(true),
            mutedColor(false) to mutedColor(true),
            dividerColor(false) to dividerColor(true),
            fieldColor(false) to fieldColor(true),
            accentColor(false) to accentColor(true),
            iconColor(false) to iconColor(true),
        )
        for ((light, dark) in pairs) {
            if (toDark && color == light) return dark
            if (!toDark && color == dark) return light
        }
        return null
    }
}
