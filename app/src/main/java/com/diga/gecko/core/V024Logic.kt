package com.diga.gecko.core

import java.net.URI
import kotlin.math.hypot

/**
 * v0.2.4 纯逻辑：悬浮键拖动/长按分离、代理开关深蓝、主页扫码/标签图标
 * 尺寸、网页添加到主页、扫码导入节点协议、本地节点折叠分组。
 *
 * vpn 悬浮拖动就断开根因：旧 attachDrag 的触摸监听在 ACTION_DOWN 和
 * 未超阈值的 MOVE 都 return false，View 自己的长按计时照常跑；位移
 * 超阈值后监听 return true 把 MOVE 消费掉，View 再也收不到 MOVE 去
 * 取消长按，于是拖着超过长按时长就触发长按断开。v0.2.4 改监听全程
 * 消费、自管点按/长按计时，位移超阈值立即取消长按（见 MainActivity）。
 */
object V024Logic {

    /** 悬浮键拖动判定阈值（dp）：位移超过即算拖动并取消长按。 */
    const val FAB_DRAG_THRESHOLD_DP = 8

    /** 悬浮键长按时长（ms）：按住不动达到才触发长按动作。 */
    const val FAB_LONG_PRESS_MS = 500L

    /** 位移是否已算拖动（欧氏距离超阈值）。 */
    fun exceedsDragThreshold(dxPx: Float, dyPx: Float, thresholdPx: Float): Boolean =
        hypot(dxPx, dyPx) > thresholdPx

    /**
     * 代理开关开启颜色：比普通强调蓝深一档，深浅模式都清晰。
     * 浅色 007AFF → 005FCC，深色 0A84FF → 0066E0（深底上仍够亮）。
     */
    fun proxySwitchColor(dark: Boolean): Int =
        if (dark) 0xFF0066E0.toInt() else 0xFF005FCC.toInt()

    /** 主页扫码入口正方形图标边长（dp）。 */
    const val SCAN_ICON_SIZE_DP = 24

    /** 多标签小正方形图标字号（v0.2.3 为 20，再改小一号）。 */
    const val TAB_ICON_TEXT_SIZE = 15

    /** 本地导入节点折叠分组标题（与订阅分组分开）。 */
    const val LOCAL_GROUP_TITLE = "本地节点"

    fun localGroupSubtitle(count: Int): String = "$count 个节点"

    /** 扫码可导入的节点协议 scheme（四协议，含 hy2/wg 别名）。 */
    val NODE_SCHEMES = listOf(
        "vless://", "hysteria2://", "hy2://",
        "vmess://", "wireguard://", "wg://",
    )

    fun isNodeLink(text: String): Boolean {
        val lower = text.trim().lowercase()
        return NODE_SCHEMES.any { lower.startsWith(it) }
    }

    /**
     * 网页能否添加到主页：只收 http/https 普通网页；
     * 主页本身、无痕标签（网址不该落到主页）不收。
     */
    fun canAddToHome(url: String?, incognito: Boolean, isHome: Boolean): Boolean {
        if (incognito || isHome || url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return false
        }
        val host = runCatching { URI(url.trim()).host }.getOrNull()
        return !host.isNullOrBlank()
    }

    /**
     * 快捷方式网址规范化（去重比较用）：去首尾空白、scheme/主机小写、
     * 去掉末尾斜杠（根路径也去掉，https://a.com/ 与 https://a.com 同一条）。
     */
    fun normalizeHomeUrl(url: String): String {
        val trimmed = url.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return trimmed
        val scheme = uri.scheme?.lowercase() ?: return trimmed
        val host = uri.host?.lowercase() ?: return trimmed
        val port = if (uri.port > 0) ":${uri.port}" else ""
        val path = (uri.rawPath ?: "").trimEnd('/')
        val query = uri.rawQuery?.let { "?$it" } ?: ""
        return "$scheme://$host$port$path$query"
    }

    /** 主页已有同网址快捷方式（规范化后比较）。 */
    fun isDuplicateShortcut(existingUrls: List<String>, url: String): Boolean {
        val target = normalizeHomeUrl(url)
        return existingUrls.any { normalizeHomeUrl(it) == target }
    }

    /** 快捷方式标题：页面标题优先，空了用主机名，再空用网址。 */
    fun shortcutTitle(title: String?, url: String): String {
        val t = title?.trim().orEmpty()
        if (t.isNotEmpty()) return t
        val host = runCatching { URI(url.trim()).host }.getOrNull()
        return host?.takeIf { it.isNotBlank() } ?: url.trim()
    }
}
