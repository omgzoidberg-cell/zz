package com.diga.gecko.core

import java.io.ByteArrayOutputStream
import java.net.URI

/**
 * 下载文件名推断等纯逻辑（不碰 Android，可 JVM 单测）。
 * 优先级：Content-Disposition filename*（RFC 5987）> filename > URL 路径末段 > "download"；
 * 名字没有扩展名时按 MIME 补扩展名。
 */
object DownloadLogic {

    private val MIME_EXTENSIONS = mapOf(
        "application/pdf" to "pdf",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/vnd.android.package-archive" to "apk",
        "application/gzip" to "gz",
        "application/x-gzip" to "gz",
        "application/x-tar" to "tar",
        "application/x-7z-compressed" to "7z",
        "application/x-rar-compressed" to "rar",
        "application/json" to "json",
        "application/msword" to "doc",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.ms-powerpoint" to "ppt",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "text/plain" to "txt",
        "text/html" to "html",
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/gif" to "gif",
        "image/webp" to "webp",
        "image/svg+xml" to "svg",
        "image/bmp" to "bmp",
        "image/avif" to "avif",
        "video/mp4" to "mp4",
        "video/webm" to "webm",
        "video/x-matroska" to "mkv",
        "audio/mpeg" to "mp3",
        "audio/ogg" to "ogg",
        "audio/wav" to "wav",
        "audio/flac" to "flac",
    )

    fun extensionForMime(mimeType: String?): String? {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
        return MIME_EXTENSIONS[mime]
    }

    /** 从 URL / Content-Disposition / MIME 推断文件名（不含目录）。 */
    fun guessFileName(url: String, contentDisposition: String?, mimeType: String?): String {
        var name = parseContentDisposition(contentDisposition)
            ?: urlPathFileName(url)
            ?: "download"
        name = sanitize(name).trim().trimEnd('.')
        if (name.isBlank() || name == "." || name == "..") name = "download"
        // 没有扩展名（或以点结尾）时按 MIME 补
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        if (ext.isBlank() || base.isBlank()) {
            val mimeExt = extensionForMime(mimeType)
            name = if (mimeExt != null) "${base.ifBlank { "download" }}.$mimeExt"
            else base.ifBlank { "download" }
        }
        return name
    }

    /** 解析 Content-Disposition 里的 filename* / filename，没有返回 null。 */
    fun parseContentDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        // filename*=UTF-8''%E6%96%87%E4%BB%B6.pdf （RFC 5987，优先）
        Regex("""filename\*\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.get(1)?.trim()?.trim('"')?.let { raw ->
                decodeRfc5987(raw)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        // filename="a b.pdf" 或 filename=a.pdf
        Regex("""filename\s*=\s*"((?:\\.|[^"\\])*)"""", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.get(1)?.let { quoted ->
                return quoted.replace("\\\"", "\"").replace("\\\\", "\\")
                    .takeIf { it.isNotBlank() }
            }
        Regex("""filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)
            .find(header)?.groupValues?.get(1)?.trim()?.trim('"')
            ?.takeIf { it.isNotBlank() }?.let { return it }
        return null
    }

    private fun decodeRfc5987(raw: String): String? {
        // charset'lang'percent-encoded
        val firstQuote = raw.indexOf('\'')
        if (firstQuote < 0) return percentDecode(raw, "UTF-8")
        val charset = raw.substring(0, firstQuote).ifBlank { "UTF-8" }
        val secondQuote = raw.indexOf('\'', firstQuote + 1)
        if (secondQuote < 0) return null
        val encoded = raw.substring(secondQuote + 1)
        return percentDecode(encoded, charset)
    }

    private fun percentDecode(text: String, charset: String): String? = runCatching {
        val bytes = ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '%' && i + 2 < text.length) {
                val hex = text.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    bytes.write(hex)
                    i += 3
                    continue
                }
            }
            bytes.write(c.code)
            i++
        }
        String(bytes.toByteArray(), charset(charset))
    }.getOrNull()

    private fun urlPathFileName(url: String): String? {
        val path = runCatching { URI(url).rawPath }.getOrNull() ?: return null
        val segment = path.substringAfterLast('/').takeIf { it.isNotBlank() } ?: return null
        return percentDecode(segment, "UTF-8") ?: segment
    }

    /** 去掉路径分隔符与控制字符，防目录穿越；保留中文等正常字符。 */
    fun sanitize(name: String): String =
        name.substringAfterLast('/').substringAfterLast('\\')
            .filter { it.code >= 0x20 && it !in "<>:\"|?*" }

    /** 与已有文件名冲突时加 " (1)"、" (2)"…（大小写不敏感比较）。 */
    fun uniqueFileName(name: String, existing: Collection<String>): String {
        val taken = existing.map { it.lowercase() }.toSet()
        if (name.lowercase() !in taken) return name
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (true) {
            val candidate = if (ext.isBlank() || base == name) "$name ($i)"
            else "$base ($i).$ext"
            if (candidate.lowercase() !in taken) return candidate
            i++
        }
    }
}
