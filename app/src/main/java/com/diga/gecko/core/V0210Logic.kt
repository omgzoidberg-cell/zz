package com.diga.gecko.core

/**
 * v0.2.10 下拉刷新误触发修复纯逻辑。
 *
 * 根因：v0.2.6 只看外层页面 ScrollDelegate 的 scrollY。聊天类页面
 * 外层固定高度永远 scrollY=0，聊天记录在内部 overflow 容器里滚，
 * 手指下滑翻旧记录被误判为顶部下拉刷新。
 *
 * 修法三层（任一层拦下都不刷新）：
 * 1) 设置开关 [resolvePullRefreshEnabled]，默认开，老数据无字段也开。
 * 2) muse.ai 域名排除 [isPullRefreshExcludedHost]：本域与任意
 *    子域都不触发；相似域名（fakemuse.ai、muse.ai.evil.com）不误伤。
 * 3) 内部滚动判断：扩展 content script 在 touchstart / scroll 时
 *    沿触点目标祖先找可滚动容器，上报「还能往上滚」；原生侧只采信
 *    与本次手势时间窗重叠、同 host 的上报（[innerStateApplies]），
 *    能滚就不刷新。滚到顶后上报变 false，原生侧把下拉起点重置到
 *    当前手指位置，须再继续拉满触发距离松手才刷新。
 *
 * 局限：content script 只注入顶层 frame，跨域 iframe 内部滚动
 * 测不到；桥未就绪/非 http 页无上报时按旧行为（靠开关与域名
 * 排除兜底）。同 host 多标签时上报可能串话，靠可见状态过滤缓解。
 */
object V0210Logic {

    /** 下拉刷新默认开（保持 v0.2.6-v0.2.9 行为）；老数据无字段视为开。 */
    const val PULL_REFRESH_DEFAULT_ENABLED = true

    fun resolvePullRefreshEnabled(stored: Boolean?): Boolean =
        stored ?: PULL_REFRESH_DEFAULT_ENABLED

    /** 内部滚动上报允许早于手势开始的窗口（ms）：滚动刚停就下拉时仍采信。 */
    const val INNER_STATE_EARLY_WINDOW_MS = 1500L

    /**
     * 从 URL 或裸 host 提取规范化 host：小写、去 scheme/userinfo/
     * 端口/路径/尾点。无法识别返回空串。纯字符串处理，不依赖 Uri，
     * 方便 JVM 测试；IPv6 字面量原样返回（不会命中排除域名）。
     */
    fun hostKey(urlOrHost: String?): String {
        var s = urlOrHost?.trim()?.lowercase() ?: return ""
        if (s.isEmpty()) return ""
        if (s.contains("://")) s = s.substringAfter("://")
        // userinfo：取最后一个 @ 之后（密码里不该有未编码 @，足够严谨）
        if (s.contains('@')) s = s.substringAfterLast('@')
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        if (s.startsWith("[")) {
            val end = s.indexOf(']')
            return if (end > 0) s.substring(1, end) else ""
        }
        s = s.substringBefore(':').trim().trimEnd('.')
        if (s.isEmpty() || s.any { it.isWhitespace() }) return ""
        return s
    }

    /**
     * muse.ai 默认不触发下拉刷新：host 等于 muse.ai 或以
     * ".muse.ai" 结尾（任意子域，如 www./chat.）才排除。
     * fakemuse.ai、evil-muse.ai、muse.ai.evil.com 都不排除。
     */
    fun isPullRefreshExcludedHost(urlOrHost: String?): Boolean {
        val host = hostKey(urlOrHost)
        return host == "muse.ai" || host.endsWith(".muse.ai")
    }

    /**
     * 单个容器「还能往上滚」的纯判定，与 content.js 同语义：
     * overflow-y 为 auto/scroll/overlay、内容比可视区高、且
     * scrollTop 离顶超过 1px（容忍亚像素误差）。
     */
    fun containerCanScrollUp(
        scrollTop: Double,
        scrollHeight: Double,
        clientHeight: Double,
        overflowY: String?,
    ): Boolean {
        val overflow = overflowY?.trim()?.lowercase()
        if (overflow != "auto" && overflow != "scroll" &&
            overflow != "overlay"
        ) {
            return false
        }
        if (scrollHeight <= clientHeight + 1.0) return false
        return scrollTop > 1.0
    }

    /**
     * 内部滚动上报是否适用于本次手势：上报时刻不早于手势开始前
     * [INNER_STATE_EARLY_WINDOW_MS]（手势进行中到达的必然适用，
     * 哪怕手势持续数秒），且上报 host 与当前页 host 一致
     * （任一为空时不靠 host 否决，避免无 host 页误判）。
     */
    fun innerStateApplies(
        reportAtMs: Long,
        gestureStartMs: Long,
        reportUrlOrHost: String?,
        pageUrlOrHost: String?,
    ): Boolean {
        if (reportAtMs <= 0L) return false
        if (reportAtMs < gestureStartMs - INNER_STATE_EARLY_WINDOW_MS) {
            return false
        }
        val reportHost = hostKey(reportUrlOrHost)
        val pageHost = hostKey(pageUrlOrHost)
        if (reportHost.isNotEmpty() && pageHost.isNotEmpty() &&
            reportHost != pageHost
        ) {
            return false
        }
        return true
    }

    /**
     * v0.2.10 完整下拉刷新判定：先过开关/域名/内部滚动三道门，
     * 再复用 v0.2.6 的几何判定（顶部、竖直占主导、非边缘区、
     * 非主页/全屏、达到触发距离）。
     */
    fun pullRefreshShouldTrigger(
        enabled: Boolean,
        pageUrl: String?,
        innerCanScrollUp: Boolean,
        dyPx: Float,
        dxPx: Float,
        scrollY: Int,
        thresholdPx: Float,
        startXPx: Float,
        viewWidthPx: Int,
        edgeZonePx: Float,
        home: Boolean,
        fullscreen: Boolean,
    ): Boolean {
        if (!enabled) return false
        if (isPullRefreshExcludedHost(pageUrl)) return false
        if (innerCanScrollUp) return false
        return V026Logic.pullRefreshShouldTrigger(
            dyPx, dxPx, scrollY, thresholdPx, startXPx, viewWidthPx,
            edgeZonePx, home, fullscreen,
        )
    }
}
