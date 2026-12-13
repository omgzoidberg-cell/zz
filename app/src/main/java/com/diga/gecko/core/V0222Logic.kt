package com.diga.gecko.core

import java.net.URLDecoder

/**
 * v0.2.22 纯逻辑：BT/磁力下载（每任务可选走节点/直连，
 * 默认走节点）与连接通知文案。只依赖 java.*，JVM 可测。
 */
object V0222Logic {

    // ------------------------------------------------ 线路

    /** BT 线路：NODE 走节点（默认，保护真实 IP）/ DIRECT 直连。 */
    const val ROUTE_NODE = "NODE"
    const val ROUTE_DIRECT = "DIRECT"

    /** 任务列表线路标：走节点 / 直连。 */
    fun routeLabel(route: String?): String =
        if (route == ROUTE_DIRECT) "直连" else "走节点"

    /** 选直连时的风险提示（添加与切换到直连都弹）。 */
    const val DIRECT_WARNING =
        "直连下载时，你的真实 IP 会暴露给其他下载同一资源的人。确定直连？"

    /**
     * 走节点任务能否运行：代理范围不是关、且内核已连接才行。
     * 代理未开时阻止并提示先开代理，绝不自动降级直连
     * （迪迦选走节点就是为保护真实 IP）。
     * 返回 null 可运行，否则中文阻止原因。
     */
    fun nodeRouteBlockReason(
        scope: ProxyScope,
        coreStarted: Boolean,
    ): String? = when {
        scope == ProxyScope.OFF ->
            "代理未开，走节点下载已暂停。先开代理再继续，不会自动改直连"
        !coreStarted ->
            "代理连接中，走节点下载稍后自动继续"
        else -> null
    }

    /** 切换线路判定：目标走节点但代理未开时阻止切换（不降级）。 */
    fun switchBlockReason(
        targetRoute: String,
        scope: ProxyScope,
        coreStarted: Boolean,
    ): String? = if (targetRoute == ROUTE_NODE) {
        nodeRouteBlockReason(scope, coreStarted)
    } else {
        null
    }

    // ------------------------------------------------ 磁力解析

    data class Magnet(
        /** 小写 hex infohash（40 位）。 */
        val infoHash: String,
        /** dn 显示名，可空。 */
        val displayName: String?,
        /** tr tracker 列表。 */
        val trackers: List<String>,
    )

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    /** base32（32 位）infohash 转 hex；非法返回 null。 */
    fun base32ToHex(input: String): String? {
        val s = input.uppercase()
        if (s.length != 32 || s.any { it !in BASE32_ALPHABET }) return null
        val out = StringBuilder()
        var buffer = 0
        var bits = 0
        for (c in s) {
            buffer = (buffer shl 5) or BASE32_ALPHABET.indexOf(c)
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.append(
                    "%02x".format((buffer shr bits) and 0xFF),
                )
            }
        }
        return out.toString().takeIf { it.length == 40 }
    }

    /**
     * 解析磁力链接：必须 magnet:?xt=urn:btih:<40位hex|32位base32>。
     * 非法返回 null（不猜、不补）。dn/tr 做 URL 解码。
     */
    fun parseMagnet(uri: String?): Magnet? {
        val raw = uri?.trim().orEmpty()
        if (!raw.startsWith("magnet:?", ignoreCase = true)) return null
        var hash: String? = null
        var name: String? = null
        val trackers = mutableListOf<String>()
        for (part in raw.substring(8).split('&')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val key = part.substring(0, eq).lowercase()
            val value = runCatching {
                URLDecoder.decode(part.substring(eq + 1), "UTF-8")
            }.getOrDefault(part.substring(eq + 1))
            when (key) {
                "xt" -> {
                    val v = value.trim()
                    if (v.startsWith("urn:btih:", ignoreCase = true)) {
                        val h = v.substring(9).trim()
                        hash = when {
                            h.length == 40 &&
                                h.all {
                                    it.isDigit() ||
                                        it.lowercaseChar() in 'a'..'f'
                                } -> h.lowercase()
                            h.length == 32 -> base32ToHex(h)
                            else -> null
                        }
                    }
                }
                "dn" -> name = value.trim().takeIf { it.isNotEmpty() }
                "tr" -> value.trim().takeIf { it.isNotEmpty() }
                    ?.let { trackers += it }
            }
        }
        val infoHash = hash ?: return null
        return Magnet(infoHash, name, trackers)
    }

    fun isMagnet(uri: String?): Boolean = parseMagnet(uri) != null

    /** 任务显示名：dn 优先，没有用 infohash 前 8 位占位。 */
    fun magnetDisplayName(magnet: Magnet): String =
        magnet.displayName ?: "磁力任务 ${magnet.infoHash.take(8)}"

    // ------------------------------------------------ 种子路径安全

    /**
     * 种子内文件路径是否安全：拒绝绝对路径、盘符、.. 穿越、
     * 空段与反斜杠穿越。libtorrent 本身也会净化，这里在添加前
     * 先校验，恶意种子直接拒绝不添加。
     */
    fun isSafeTorrentPath(path: String?): Boolean {
        val p = path?.trim().orEmpty()
        if (p.isEmpty()) return false
        if (p.startsWith("/") || p.startsWith("\\")) return false
        if (p.length >= 2 && p[1] == ':' && p[0].isLetter()) return false
        val segments = p.replace('\\', '/').split('/')
        return segments.all { it.isNotEmpty() && it != "." && it != ".." }
    }

    /** 全部文件路径都安全才可添加种子。 */
    fun torrentPathsSafe(paths: List<String>): Boolean =
        paths.isNotEmpty() && paths.all { isSafeTorrentPath(it) }

    // ------------------------------------------------ 状态映射

    /**
     * libtorrent 状态名 -> 下载记录状态。
     * seeding/finished 做种中；downloading/downloading_metadata/
     * checking_* 运行中；paused 已暂停；error 失败。
     */
    fun btRecordStatus(
        libState: String?,
        paused: Boolean,
        hasError: Boolean,
        progress: Double,
    ): String = when {
        hasError -> "FAILED"
        paused -> "PAUSED"
        libState == "SEEDING" || libState == "FINISHED" -> "SEEDING"
        progress >= 1.0 && libState != null -> "SEEDING"
        else -> "RUNNING"
    }

    /** BT 任务在下载页的分区（做种归已完成）。 */
    fun btSection(status: String?): String = when (status) {
        "RUNNING", "PAUSED" -> "下载中"
        "DONE", "SEEDING" -> "已完成"
        else -> "失败"
    }

    /** BT 行副标题：线路标 + 状态文案由调用方拼进度，这里给状态词。 */
    fun btStateLabel(status: String?, peers: Int): String = when (status) {
        "RUNNING" -> if (peers > 0) "下载中 · $peers 个连接" else "找资源中"
        "PAUSED" -> "已暂停"
        "SEEDING" -> "做种中"
        "DONE" -> "已完成"
        else -> "失败"
    }

    /** BT 长按菜单：按状态给动作，含切换线路与删文件。 */
    fun btMenuActions(status: String?, route: String?): List<String> {
        val out = mutableListOf<String>()
        when (status) {
            "RUNNING" -> out += "暂停"
            "PAUSED" -> out += "继续下载"
            "SEEDING" -> {
                out += "打开"
                out += "停止做种"
            }
            "DONE" -> out += "打开"
            else -> out += "继续下载"
        }
        if (status == "RUNNING" || status == "PAUSED" ||
            status == "SEEDING"
        ) {
            out += "选择文件"
        }
        out += if (route == ROUTE_DIRECT) "切换为走节点" else "切换为直连"
        out += "复制链接"
        out += "删除任务"
        out += "删除任务和文件"
        return out
    }

    // ------------------------------------------------ 通知文案

    /** v0.2.22 连接通知只显示三个字（节点不通保留）。 */
    fun connectionNotificationText(nodeUnhealthy: Boolean): String =
        if (nodeUnhealthy) "节点不通" else "已连接"
}
