package com.diga.gecko.core

import java.net.URI

/**
 * 网站图标（favicon）纯逻辑：从首页 HTML 提取 <link rel=icon> 等声明，
 * 解析相对路径，并给出 /favicon.ico 兜底。下载/缓存见 ViewModel。
 */
object FaviconLogic {

    private val LINK_TAG = Regex("""<link\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR = Regex(
        """([a-zA-Z-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
    )

    /** 页面所属站点根地址（scheme://host[:port]），非法返回 null。 */
    fun siteOrigin(pageUrl: String): String? {
        val uri = runCatching { URI(pageUrl.trim()) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host ?: return null
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$portPart"
    }

    /** 缓存键：按主机名存一份图标，同站不同页面共用。 */
    fun cacheKey(pageUrl: String): String? =
        runCatching { URI(pageUrl.trim()).host?.lowercase() }.getOrNull()
            ?.takeIf { it.isNotBlank() }

    fun fallbackIconUrl(pageUrl: String): String? =
        siteOrigin(pageUrl)?.let { "$it/favicon.ico" }

    /**
     * 从 HTML 提取候选图标 URL（已解析为绝对地址、去重、按优先序排）：
     * apple-touch-icon（尺寸大者优先）> icon/shortcut icon（尺寸接近 64~180 优先）
     * > mask-icon。data: 图标跳过（无法下载缓存）。
     */
    fun extractIconUrls(html: String, pageUrl: String): List<String> {
        val base = runCatching { URI(pageUrl.trim()) }.getOrNull() ?: return emptyList()
        data class Candidate(val url: String, val rank: Int, val size: Int)
        val candidates = mutableListOf<Candidate>()
        for (match in LINK_TAG.findAll(html)) {
            val attrs = mutableMapOf<String, String>()
            for (attr in ATTR.findAll(match.value)) {
                val value = attr.groupValues[2].ifEmpty {
                    attr.groupValues[3].ifEmpty { attr.groupValues[4] }
                }
                attrs[attr.groupValues[1].lowercase()] = value
            }
            val rel = attrs["rel"]?.lowercase()?.trim() ?: continue
            val href = attrs["href"]?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            if (href.startsWith("data:", ignoreCase = true)) continue
            val rank = when {
                rel.contains("apple-touch-icon") -> 0
                rel == "icon" || rel == "shortcut icon" || rel.endsWith(" icon") -> 1
                rel.contains("mask-icon") -> 2
                else -> continue
            }
            val resolved = runCatching { base.resolve(href).toString() }.getOrNull()
                ?: continue
            if (!resolved.startsWith("http://") && !resolved.startsWith("https://")) {
                continue
            }
            candidates += Candidate(resolved, rank, parseSize(attrs["sizes"]))
        }
        return candidates
            .sortedWith(
                compareBy<Candidate> { it.rank }
                    .thenByDescending { sizeScore(it.size) },
            )
            .map { it.url }
            .distinct()
    }

    /** sizes="180x180" / "any" 解析为边长，未知为 0。 */
    fun parseSize(sizes: String?): Int {
        if (sizes.isNullOrBlank()) return 0
        if (sizes.trim().equals("any", ignoreCase = true)) return 512
        return sizes.split(Regex("\\s+"))
            .mapNotNull { it.substringBefore('x').substringBefore('X').toIntOrNull() }
            .maxOrNull() ?: 0
    }

    /** 尺寸评分：64~256 最适合主页图标，过小（16）或过大都靠后；未知居中。 */
    private fun sizeScore(size: Int): Int = when {
        size == 0 -> 50
        size in 64..256 -> 100 + size / 16
        size > 256 -> 60
        else -> size
    }
}
