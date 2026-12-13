package com.diga.gecko.core

/**
 * 「一直翻译」名单与翻译悬浮按键的纯逻辑（v0.3.4）。
 * 只依赖 java.*，方便 JVM 单元测试。
 */
object AutoTranslateLogic {

    /** 从 URL 或裸域名提取规范化域名：小写、去 www. 前缀/端口/路径；非法返回 null。 */
    fun domainOf(input: String?): String? {
        var d = input?.trim()?.lowercase() ?: return null
        if (d.isEmpty()) return null
        if (d.contains("://")) d = d.substringAfter("://")
        d = d.substringBefore('/').substringBefore('?').substringBefore('#')
        d = d.substringBefore(':').trim().trimEnd('.')
        if (d.startsWith("www.")) d = d.removePrefix("www.")
        if (d.isEmpty() || !d.contains('.')) return null
        if (!d.all { it.isLetterOrDigit() || it == '-' || it == '.' }) return null
        if (d.startsWith(".") || d.endsWith(".") || d.contains("..")) return null
        return d
    }

    /** 名单匹配：域名相等或为名单域名的子域名（bbc.com 命中 www.bbc.com / news.bbc.com）。 */
    fun matches(domains: List<String>, urlOrDomain: String?): Boolean {
        val host = domainOf(urlOrDomain) ?: return false
        return domains.any { raw ->
            val domain = domainOf(raw) ?: return@any false
            host == domain || host.endsWith(".$domain")
        }
    }

    /** 加入名单（规范化+去重，非法域名原样返回）。 */
    fun add(domains: List<String>, urlOrDomain: String?): List<String> {
        val domain = domainOf(urlOrDomain) ?: return domains
        return if (domains.any { domainOf(it) == domain }) domains
        else domains + domain
    }

    /** 从名单移除（按规范化域名比对）。 */
    fun remove(domains: List<String>, urlOrDomain: String?): List<String> {
        val domain = domainOf(urlOrDomain) ?: return domains
        return domains.filter { domainOf(it) != domain }
    }
}

/** 翻译悬浮按键状态：空闲（未翻译）/ 翻译中 / 已翻译（再点切回原文）。 */
enum class TranslateFabState { IDLE, TRANSLATING, TRANSLATED }

object TranslateFabLogic {

    fun state(translating: Boolean, translated: Boolean): TranslateFabState = when {
        translating -> TranslateFabState.TRANSLATING
        translated -> TranslateFabState.TRANSLATED
        else -> TranslateFabState.IDLE
    }

    /** 悬浮键纵向位置比例钳制到 0..1（0=顶部，1=底部栏上方）。 */
    fun clampYFraction(fraction: Float): Float =
        if (fraction.isNaN()) 0.75f else fraction.coerceIn(0f, 1f)

}
