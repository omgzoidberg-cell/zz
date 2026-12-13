package com.diga.gecko.core

import com.diga.gecko.data.SearchEngine

/**
 * 地址栏输入判断：像网址就补 https://，否则当搜索词。
 * v0.3.2 起搜索引擎只保留 Google，[engine] 参数仅为兼容旧调用而保留、直接忽略。
 */
object UrlNormalizer {

    fun normalize(input: String, engine: SearchEngine = SearchEngine.GOOGLE): String {
        val text = input.trim()
        if (text.isEmpty()) return "about:blank"
        if (text.startsWith("http://") || text.startsWith("https://") ||
            text.startsWith("about:") || text.startsWith("data:")
        ) {
            return text
        }
        val looksLikeHost = !text.contains(' ') &&
            (text.contains('.') || text.startsWith("localhost")) &&
            !text.contains('?')
        return if (looksLikeHost) {
            "https://$text"
        } else {
            googleSearchUrl(text)
        }
    }

    fun googleSearchUrl(query: String): String =
        SearchEngine.GOOGLE.searchUrl(query)
}
