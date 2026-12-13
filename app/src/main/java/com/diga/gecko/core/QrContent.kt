package com.diga.gecko.core

import java.net.URI

/** 主页扫码结果分类：网址打开 / 普通文字搜索 / 节点链接导入 / 其他文本展示。 */
sealed class QrContent {
    data class Url(val url: String) : QrContent()
    data class Search(val query: String) : QrContent()
    data class NodeLink(val link: String) : QrContent()
    data class Text(val text: String) : QrContent()
}

object QrContentLogic {

    fun classify(raw: String): QrContent {
        val text = raw.trim()
        if (text.isEmpty()) return QrContent.Text(text)
        val lower = text.lowercase()
        // 四协议节点链接（v0.2.4 补 vmess/wireguard，扫码导入用）
        if (V024Logic.isNodeLink(text)) {
            return QrContent.NodeLink(text)
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            val host = runCatching { URI(text).host }.getOrNull()
            return if (!host.isNullOrBlank()) QrContent.Url(text)
            else QrContent.Text(text)
        }
        // 其他结构化内容（WIFI:/mailto:/tel:/otpauth:/BEGIN:VCARD 等）不搜索，只展示
        val schemeMatch = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""").find(text)
        if (schemeMatch != null) return QrContent.Text(text)
        // 裸域名（无空格、含点）当网址打开
        if (!text.contains(' ') && !text.contains('\n') &&
            text.contains('.') && !text.contains('?')
        ) {
            val host = runCatching { URI("https://$text").host }.getOrNull()
            if (!host.isNullOrBlank() && host.contains('.')) {
                return QrContent.Url("https://$text")
            }
        }
        return QrContent.Search(text)
    }
}
