package com.diga.gecko.core

import java.net.URI

/**
 * v0.2.8 纯逻辑：文字缩放按网站记住、下载点按停止。
 *
 * Gecko fontSizeFactor 是 runtime 全局值，没有 per-site 接口；
 * 按站记住靠导航/切标签时按当前 host 切换全局比例实现。
 * 未单独设置的站点跟随全局 textZoom。
 */
object V028Logic {

    /** 从 URL 或 host 提取小写 host；非 http/https 或解析失败返回空串。 */
    fun hostKey(urlOrHost: String?): String {
        val raw = urlOrHost?.trim()?.lowercase().orEmpty()
        if (raw.isEmpty()) return ""
        if (!raw.contains("://")) return raw.substringBefore('/').substringBefore(':')
        return runCatching {
            val uri = URI(raw)
            if (uri.scheme != "http" && uri.scheme != "https") ""
            else uri.host?.lowercase().orEmpty()
        }.getOrDefault("")
    }

    /** 当前站点实际比例：有本站记录用本站，否则全局（都吸附档位）。 */
    fun effectiveTextZoom(globalPercent: Int, siteTextZoom: Map<String, Int>,
                          urlOrHost: String?): Int {
        val host = hostKey(urlOrHost)
        val site = if (host.isEmpty()) null else siteTextZoom[host]
        return V025Logic.normalizeTextZoom(site ?: globalPercent)
    }

    fun hasSiteTextZoom(siteTextZoom: Map<String, Int>, urlOrHost: String?): Boolean {
        val host = hostKey(urlOrHost)
        return host.isNotEmpty() && siteTextZoom.containsKey(host)
    }

    /** 设置/清除本站比例，返回新 map（percent=null 清除，跟随全局）。 */
    fun withSiteTextZoom(siteTextZoom: Map<String, Int>, urlOrHost: String?,
                         percent: Int?): Map<String, Int> {
        val host = hostKey(urlOrHost)
        if (host.isEmpty()) return siteTextZoom
        val next = LinkedHashMap(siteTextZoom)
        if (percent == null) next.remove(host)
        else next[host] = V025Logic.normalizeTextZoom(percent)
        return next
    }

    /** 下载列表点按动作：进行中点一下停止，已完成打开，其余出菜单。 */
    fun downloadTapAction(status: String, hasLocalUri: Boolean): String = when {
        status == "RUNNING" -> "取消下载"
        status == "DONE" && hasLocalUri -> "打开"
        else -> "菜单"
    }
}
