package com.diga.gecko.core

/**
 * v0.2.21 纯逻辑：下载页 Via 式分组、下载文件打开分发、
 * 仅浏览器代理状态栏通知状态机、谷歌商店强制规则。
 */
object V0221Logic {

    // ------------------------------------------------ 下载分组

    /** 下载页分区：下载中（含暂停）/ 已完成 / 失败。 */
    fun downloadSection(status: String?): String = when (status) {
        "RUNNING", "PAUSED" -> "下载中"
        "DONE" -> "已完成"
        else -> "失败"
    }

    val DOWNLOAD_SECTIONS: List<String> = listOf("下载中", "已完成", "失败")

    /** 进度条百分比 0..100；总大小未知返回 -1（不定进度）。 */
    fun progressPercent(downloaded: Long, total: Long): Int {
        if (total <= 0) return -1
        return ((downloaded.coerceIn(0, total) * 100) / total).toInt()
    }

    // ------------------------------------------------ 打开文件

    const val APK_MIME = "application/vnd.android.package-archive"

    private val EXT_MIME: Map<String, String> = mapOf(
        "apk" to APK_MIME,
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg",
        "png" to "image/png", "gif" to "image/gif",
        "webp" to "image/webp", "bmp" to "image/bmp",
        "mp3" to "audio/mpeg", "m4a" to "audio/mp4",
        "aac" to "audio/aac", "ogg" to "audio/ogg",
        "flac" to "audio/flac", "wav" to "audio/wav",
        "mp4" to "video/mp4", "mkv" to "video/x-matroska",
        "webm" to "video/webm", "mov" to "video/quicktime",
        "pdf" to "application/pdf",
        "txt" to "text/plain", "md" to "text/plain",
        "zip" to "application/zip",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument" +
            ".wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument" +
            ".spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument" +
            ".presentationml.presentation",
    )

    /**
     * 打开已下载文件用的 MIME：扩展名优先（下载记录里的 MIME
     * 可能是服务器给的 octet-stream，APK 尤其常见，扩展名
     * 是 .apk 就必须按安装包打开）；扩展名认不出再用记录值；
     * 都没有返回通配 MIME 让系统选打开方式。
     */
    fun openMime(fileName: String?, recordedMime: String?): String {
        val ext = fileName?.substringAfterLast('.', "")
            ?.lowercase()?.trim().orEmpty()
        EXT_MIME[ext]?.let { return it }
        val recorded = recordedMime?.substringBefore(';')?.trim()
            ?.lowercase().orEmpty()
        if (recorded.isNotEmpty() &&
            recorded != "application/octet-stream" &&
            recorded != "binary/octet-stream"
        ) {
            return recorded
        }
        return "*/*"
    }

    fun isApk(fileName: String?, recordedMime: String?): Boolean =
        openMime(fileName, recordedMime) == APK_MIME

    /** 下载长按菜单（Via 式）：状态动作 + 分享/复制链接/打开方式。 */
    fun downloadMenuActions(status: String?, hasLocal: Boolean): List<String> {
        val out = mutableListOf<String>()
        when (status) {
            "RUNNING" -> { out += "暂停"; out += "取消下载" }
            "PAUSED" -> { out += "继续下载"; out += "取消下载" }
            "DONE" -> if (hasLocal) { out += "打开"; out += "打开方式" }
            else -> if (hasLocal) { out += "打开"; out += "打开方式" }
        }
        if (hasLocal && status == "DONE") out += "分享"
        out += "复制链接"
        out += "删除"
        return out
    }

    // ------------------------------------------------ 状态栏通知

    /**
     * 仅浏览器代理状态栏通知判定：只在「仅浏览器」范围、
     * 设置开启、内核已连接时显示（全局系统有 VPN 通知不重复，
     * 关代理消失）。节点不通时通知文案同步变「节点不通」，
     * 不假装已连接。
     */
    fun browserProxyNotification(
        scope: ProxyScope,
        enabledInSettings: Boolean,
        coreStarted: Boolean,
        nodeName: String?,
        nodeUnhealthy: Boolean,
    ): String? {
        if (!enabledInSettings) return null
        if (scope != ProxyScope.BROWSER) return null
        if (!coreStarted) return null
        val node = nodeName?.takeIf { it.isNotBlank() } ?: "当前节点"
        return if (nodeUnhealthy) {
            "仅浏览器代理 · 节点不通 · $node"
        } else {
            "仅浏览器代理已连接 · $node"
        }
    }

    const val BROWSER_PROXY_NOTIF_TITLE = "zz 代理"
    const val BROWSER_PROXY_NOTIF_PREF = "browserProxyNotification"
    const val EXTRA_OPEN_PROXY = "open_proxy"

    // ------------------------------------------------ 谷歌商店规则

    /**
     * 谷歌商店/服务强制走国外节点 + 远程解析的域名后缀
     * （v0.2.21 在 v0.2.18 子集上补商店下载链路）：
     * play.googleapis.com / android.clients.google.com 被
     * googleapis.com / google.com 后缀覆盖；下载 CDN
     * *.gvt1.com / *.gvt2.com / *.ggpht.com / *.googleusercontent.com
     * 单列。规则在 ConfigBuilder 中排在 geosite-cn/geoip-cn
     * 国内规则之前，DNS 规则同样排在国内本地解析之前。
     */
    val GOOGLE_PLAY_FORCE_SUFFIXES: List<String> = listOf(
        "google.com",
        "googleapis.com",
        "gstatic.com",
        "googleusercontent.com",
        "gvt1.com",
        "gvt2.com",
        "ggpht.com",
        "youtube.com",
        "ytimg.com",
        "googlevideo.com",
        "android.com",
    )

    /** 商店关键域名是否被强制后缀覆盖（测试与自查用）。 */
    fun googlePlayDomainForced(host: String): Boolean {
        val h = host.lowercase().trim().trimEnd('.')
        return GOOGLE_PLAY_FORCE_SUFFIXES.any { suffix ->
            h == suffix || h.endsWith(".$suffix")
        }
    }
}
