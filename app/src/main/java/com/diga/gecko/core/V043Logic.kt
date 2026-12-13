package com.diga.gecko.core

/**
 * v0.4.3 纯逻辑：代理页底部三按键（系统/浏览器/订阅）切换状态、
 * 国内/国外节点信息折叠、下载实时网速（滑动平均）与剩余时间估计。
 */

/** 代理页底部三按键（像微信底栏），顺序固定：系统、浏览器、订阅。 */
enum class ProxyTab(val label: String) {
    SYSTEM("系统"),
    BROWSER("浏览器"),
    SUBSCRIPTION("订阅"),
    ;

    companion object {
        /** 首次打开默认停在浏览器页；之后记住上次选的页。 */
        val DEFAULT: ProxyTab = BROWSER

        fun fromName(name: String?): ProxyTab =
            entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

object ProxyPageLogic {
    /** 底部按键顺序：系统、浏览器、订阅。 */
    val tabs: List<ProxyTab> = listOf(
        ProxyTab.SYSTEM,
        ProxyTab.BROWSER,
        ProxyTab.SUBSCRIPTION,
    )

    /** 国内/国外折叠状态的键：两侧各自独立，如 "BROWSER-国内"。 */
    fun collapseKey(side: ProxySide, title: String): String = "${side.name}-$title"

    fun isExpanded(expandedKeys: Set<String>, key: String): Boolean =
        key in expandedKeys

    /** 点按折叠行：展开 <-> 收起，返回新集合（不改原集合）。 */
    fun toggled(expandedKeys: Set<String>, key: String): Set<String> =
        if (key in expandedKeys) expandedKeys - key else expandedKeys + key
}

/**
 * 下载网速滑动平均：保留最近 [windowMs] 内的 (时刻, 已下载) 采样，
 * 速度 = 窗口内字节增量 / 时间增量，防单次采样跳动。
 * 采样时刻须单调递增；已下载量回退（重下）时重置。
 */
class DownloadSpeedTracker(
    private val windowMs: Long = 3_000,
) {
    private val samples = ArrayDeque<Pair<Long, Long>>()

    /** 记录一次进度，返回当前滑动平均速度（字节/秒）；样本不足返回 0。 */
    fun update(nowMs: Long, downloadedBytes: Long): Long {
        val last = samples.lastOrNull()
        if (last != null && (nowMs < last.first || downloadedBytes < last.second)) {
            samples.clear()
        }
        if (last == null || nowMs > last.first || downloadedBytes != last.second) {
            samples.addLast(nowMs to downloadedBytes)
        }
        while (samples.size > 1 && nowMs - samples.first().first > windowMs) {
            samples.removeFirst()
        }
        if (samples.size < 2) return 0
        val (startMs, startBytes) = samples.first()
        val elapsedMs = nowMs - startMs
        if (elapsedMs <= 0) return 0
        return (downloadedBytes - startBytes) * 1000 / elapsedMs
    }

    fun reset() {
        samples.clear()
    }
}

object DownloadSpeedLogic {
    /** 剩余秒数估计；总大小未知/速度为 0 返回 null，已下完返回 0。 */
    fun etaSeconds(downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long): Long? {
        if (totalBytes <= 0) return null
        val remaining = totalBytes - downloadedBytes
        if (remaining <= 0) return 0
        if (speedBytesPerSec <= 0) return null
        return (remaining + speedBytesPerSec - 1) / speedBytesPerSec
    }

    /** 速度文案：如 "3.2 MB/s"、"512 KB/s"、"0 B/s"。 */
    fun formatSpeed(speedBytesPerSec: Long): String =
        "${formatBytes(speedBytesPerSec.coerceAtLeast(0))}/s"

    /** 剩余时间文案：如 "剩余 9秒"、"剩余 2分05秒"、"剩余 1小时03分"。 */
    fun formatEta(etaSeconds: Long): String = when {
        etaSeconds < 60 -> "剩余 ${etaSeconds}秒"
        etaSeconds < 3600 -> "剩余 ${etaSeconds / 60}分%02d秒".format(etaSeconds % 60)
        else -> "剩余 ${etaSeconds / 3600}小时%02d分".format((etaSeconds % 3600) / 60)
    }

    /**
     * 下载中一行文案：网速 + 已下载/总大小 + 剩余时间；
     * 总大小未知时只显示网速与已下载量。
     */
    fun progressLabel(
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
    ): String {
        val speed = formatSpeed(speedBytesPerSec)
        if (totalBytes <= 0) {
            return "下载中 $speed · ${formatBytes(downloadedBytes)}"
        }
        val base = "下载中 $speed · ${formatBytes(downloadedBytes)}" +
            " / ${formatBytes(totalBytes)}"
        val eta = etaSeconds(downloadedBytes, totalBytes, speedBytesPerSec)
        return if (eta != null && eta > 0) "$base · ${formatEta(eta)}" else base
    }

    /** 字节数格式化：B / KB / MB / GB，保留一位小数。 */
    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = "B"
        for (u in units) {
            value /= 1024
            unit = u
            if (value < 1024) break
        }
        return String.format("%.1f %s", value, unit)
    }
}
