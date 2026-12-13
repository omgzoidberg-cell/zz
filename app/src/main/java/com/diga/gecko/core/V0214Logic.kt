package com.diga.gecko.core

import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * v0.2.14 纯逻辑：主页壁纸轮换（必应每日一图）+ 缓存大小优化。
 *
 * 壁纸：默认开、必应每日一图，每天最多更新一次（失败当天不重试
 * 轰炸，沿用上一张，绝不白屏）；可关（纯白/纯黑主页）、可选
 * 相册图、可手动换一张（取必应前几天的图轮换）。
 *
 * 缓存：网页缓存上限 300MB（v0.2.17 由 200MB 上调）（Gecko prefs，pref 名已在
 * GeckoView 162 libxul 中核实存在：browser.cache.disk.capacity /
 * smart_size.enabled / memory.capacity / max_entry_size）；
 * favicon/翻译/壁纸/上传临时/日志/下载残留各有上限与淘汰规则。
 * 清理只动明确缓存目录，路径规范化校验防误删用户数据；
 * 已暂停/下载中的 partial 绝不自动清理（续传靠它）。
 */
object V0214Logic {

    // ------------------------------------------------ 壁纸

    const val WALLPAPER_MODE_BING = "BING"
    const val WALLPAPER_MODE_CUSTOM = "CUSTOM"

    /** 必应壁纸缓存子目录（cacheDir 下）。 */
    const val WALLPAPER_CACHE_DIR = "wallpaper"

    /** 相册自选壁纸子目录（filesDir 下，清缓存不动它）。 */
    const val WALLPAPER_CUSTOM_DIR = "wallpaper-custom"

    /** 必应壁纸只留最近几张。 */
    const val WALLPAPER_KEEP = 3

    /** 单张壁纸下载上限（防异常大图吃流量/内存）。 */
    const val WALLPAPER_MAX_BYTES = 8 * 1024 * 1024

    /** 解码目标长边上限（px），按屏幕缩放防 OOM。 */
    const val WALLPAPER_DECODE_MAX_PX = 1600

    /** 手动换一张时往前翻的天数范围（必应 idx 0..7）。 */
    const val WALLPAPER_MANUAL_MAX_IDX = 7

    /** 必应每日一图接口（idx=0 今天，1 昨天…）。 */
    fun bingApiUrl(idx: Int): String {
        val i = idx.coerceIn(0, WALLPAPER_MANUAL_MAX_IDX)
        return "https://www.bing.com/HPImageArchive.aspx" +
            "?format=js&idx=$i&n=1&mkt=zh-CN"
    }

    /**
     * 解析必应接口 JSON，返回图片直链；解析失败返回 null。
     * 优先用 images[0].url（相对路径补域名），没有则用
     * urlbase + _1920x1080.jpg 拼。
     */
    fun parseBingImageUrl(json: String): String? {
        return try {
            val images = JSONObject(json).optJSONArray("images")
                ?: return null
            if (images.length() == 0) return null
            val first = images.optJSONObject(0) ?: return null
            val url = first.optString("url").trim()
            if (url.isNotEmpty()) {
                return if (url.startsWith("http")) url
                else "https://www.bing.com$url"
            }
            val base = first.optString("urlbase").trim()
            if (base.isEmpty()) null
            else "https://www.bing.com${base}_1920x1080.jpg"
        } catch (e: Exception) {
            null
        }
    }

    /** 解析必应接口里的图片日期（enddate，yyyyMMdd），没有返回空。 */
    fun parseBingDate(json: String): String {
        return try {
            val images = JSONObject(json).optJSONArray("images")
                ?: return ""
            if (images.length() == 0) ""
            else images.optJSONObject(0)?.optString("enddate")?.trim()
                ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * 今天要不要拉新壁纸：开关开 + 必应模式 + 还没拉过今天的
     * （含失败记录——失败当天不重试，明天再试，防无网时反复请求）。
     * [lastAttemptDate] 为上次尝试日期 yyyyMMdd。
     */
    fun shouldFetchWallpaper(
        enabled: Boolean,
        mode: String,
        lastAttemptDate: String,
        today: String,
    ): Boolean = enabled &&
        mode == WALLPAPER_MODE_BING &&
        lastAttemptDate != today

    /** 手动换一张的下一个 idx（0→1→…→7→0 循环）。 */
    fun nextManualIdx(currentIdx: Int): Int =
        (currentIdx + 1) % (WALLPAPER_MANUAL_MAX_IDX + 1)

    /** 壁纸缓存文件名（按日期，天然去重）。 */
    fun wallpaperFileName(date: String): String {
        val safe = date.filter { it.isDigit() }.take(8)
        return "bing-${if (safe.isEmpty()) "latest" else safe}.jpg"
    }

    /**
     * 壁纸遮罩：均匀深色层保证白字可读。最坏情况壁纸纯白，
     * 60% 黑遮罩后背景灰度约 102，白字对比度 > 4.5（WCAG AA）。
     */
    const val WALLPAPER_SCRIM_ALPHA = 0x99

    fun wallpaperScrimColor(): Int = (WALLPAPER_SCRIM_ALPHA shl 24)

    /** 壁纸上的文字色：白（配遮罩 + 阴影）。 */
    fun wallpaperTextColor(): Int = 0xFFFFFFFF.toInt()

    /** 壁纸上的次级文字色（添加等）：白 85%。 */
    fun wallpaperMutedTextColor(): Int = 0xD9FFFFFF.toInt()

    /**
     * 毛玻璃底：浅色模式白 88%（深字），深色模式黑 55%（白字），
     * 搜索框与快捷图标盒共用，壁纸透出来一点但文字不糊。
     */
    fun wallpaperGlassColor(dark: Boolean): Int =
        if (dark) 0x8C000000.toInt() else 0xE0FFFFFF.toInt()

    /** 毛玻璃上的文字色。 */
    fun wallpaperGlassTextColor(dark: Boolean): Int =
        if (dark) 0xFFFFFFFF.toInt() else 0xFF1C1C1E.toInt()

    /** 毛玻璃上的次级/提示文字色。 */
    fun wallpaperGlassMutedColor(dark: Boolean): Int =
        if (dark) 0xBFFFFFFF.toInt() else 0xFF636366.toInt()

    /** 相对亮度（WCAG），对比度断言用。 */
    fun relativeLuminance(argb: Int): Double {
        fun channel(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.03928) s / 12.92
            else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** 两色对比度（1..21）。 */
    fun contrastRatio(fg: Int, bg: Int): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        val hi = max(l1, l2)
        val lo = min(l1, l2)
        return (hi + 0.05) / (lo + 0.05)
    }

    /** 颜色叠在底色上的实际显示色（alpha 合成）。 */
    fun compositeOver(fg: Int, bg: Int): Int {
        val a = ((fg ushr 24) and 0xFF) / 255.0
        fun mix(f: Int, b: Int): Int =
            (f * a + b * (1 - a)).toInt().coerceIn(0, 255)
        val r = mix((fg shr 16) and 0xFF, (bg shr 16) and 0xFF)
        val g = mix((fg shr 8) and 0xFF, (bg shr 8) and 0xFF)
        val b = mix(fg and 0xFF, bg and 0xFF)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * 解码采样率：长边压到 [WALLPAPER_DECODE_MAX_PX] 以内，
     * 2 的幂次采样（BitmapFactory inSampleSize 语义）。
     */
    fun decodeSampleSize(width: Int, height: Int): Int {
        if (width <= 0 || height <= 0) return 1
        var sample = 1
        var w = width
        var h = height
        while (max(w, h) > WALLPAPER_DECODE_MAX_PX) {
            sample *= 2
            w /= 2
            h /= 2
        }
        return sample
    }

    // ------------------------------------------------ 缓存上限

    /** 网页磁盘缓存上限（KB，Gecko pref 单位）：300MB（v0.2.17 上调）。 */
    const val WEB_CACHE_CAP_KB = 300 * 1024

    /** 网页内存缓存上限（KB）：32MB。 */
    const val WEB_MEMORY_CACHE_CAP_KB = 32 * 1024

    /** 单条网页缓存上限（KB）：16MB，大文件不进缓存。 */
    const val WEB_CACHE_MAX_ENTRY_KB = 16 * 1024

    /** favicon 磁盘缓存：最多文件数 / 总字节，超了删最旧。 */
    const val FAVICON_MAX_FILES = 200
    const val FAVICON_MAX_BYTES = 5L * 1024 * 1024

    /** 翻译缓存落盘字节上限（条数上限已有 600，再加字节闸）。 */
    const val TRANSLATE_CACHE_MAX_BYTES = 2 * 1024 * 1024

    /** 崩溃日志超过这个大小自动清（box.log 每次内核启动自删）。 */
    const val CRASH_LOG_MAX_BYTES = 512L * 1024

    /** 无下载记录的 partial 残留保留时长（无记录无法续传）。 */
    const val ORPHAN_PARTIAL_KEEP_MS = 24L * 3600 * 1000

    /** 失败下载的 partial 保留时长（期间可重试续传）。 */
    const val FAILED_PARTIAL_KEEP_MS = 7L * 24 * 3600 * 1000

    /** Gecko prefs 配置行（写进 geckoview-config.yaml）。 */
    fun geckoCachePrefsYaml(): String =
        "  browser.cache.disk.enable: true\n" +
            "  browser.cache.disk.smart_size.enabled: false\n" +
            "  browser.cache.disk.capacity: $WEB_CACHE_CAP_KB\n" +
            "  browser.cache.disk.max_entry_size: " +
            "$WEB_CACHE_MAX_ENTRY_KB\n" +
            "  browser.cache.memory.capacity: " +
            "$WEB_MEMORY_CACHE_CAP_KB\n"

    // ------------------------------------------------ 清理边界

    /** 一个缓存文件条目（纯数据，淘汰计划用）。 */
    data class CacheEntry(
        val name: String,
        val sizeBytes: Long,
        val modifiedMs: Long,
    )

    /**
     * 淘汰计划：按修改时间从旧到新删，直到文件数与总字节都
     * 不超限。[protectedNames] 永不删（当前壁纸/已暂停下载等）。
     * 返回要删的文件名列表。
     */
    @JvmOverloads
    fun evictionPlan(
        entries: List<CacheEntry>,
        maxFiles: Int,
        maxBytes: Long,
        protectedNames: Set<String> = emptySet(),
    ): List<String> {
        var count = entries.size
        var bytes = entries.sumOf { it.sizeBytes }
        if (count <= maxFiles && bytes <= maxBytes) return emptyList()
        val evict = ArrayList<String>()
        val oldestFirst = entries
            .filter { it.name !in protectedNames }
            .sortedBy { it.modifiedMs }
        for (e in oldestFirst) {
            if (count <= maxFiles && bytes <= maxBytes) break
            evict.add(e.name)
            count--
            bytes -= e.sizeBytes
        }
        return evict
    }

    /**
     * 路径安全校验：[file] 规范化后必须严格位于 [root] 目录内
     * （不能是 root 本身、不能 .. 逃逸、不能是符号链接指外）。
     * 清理前逐个过这道闸，防误删用户数据。
     */
    fun isSafeCacheFile(root: File, file: File): Boolean {
        return try {
            val rootPath = root.canonicalFile.path
            val filePath = file.canonicalFile.path
            filePath.length > rootPath.length &&
                filePath.startsWith(rootPath + File.separator)
        } catch (e: Exception) {
            false
        }
    }

    /**
     * partial 残留能不能自动清：
     * - 记录状态 PAUSED/RUNNING：绝不清（续传靠它）
     * - 记录状态 FAILED：超过 7 天才清
     * - 无记录（孤儿）：超过 24 小时才清（无法续传，留着没用）
     * - 记录 DONE 还留着 partial：是残留，可清
     */
    fun shouldCleanPartial(
        recordStatus: String?,
        modifiedMs: Long,
        nowMs: Long,
    ): Boolean {
        val age = nowMs - modifiedMs
        return when (recordStatus) {
            "PAUSED", "RUNNING" -> false
            "DONE" -> true
            "FAILED" -> age > FAILED_PARTIAL_KEEP_MS
            else -> age > ORPHAN_PARTIAL_KEEP_MS
        }
    }

    /** 翻译缓存要不要瘦身：条数或字节任一超限。 */
    fun translateCacheNeedsTrim(
        entryCount: Int,
        approxBytes: Int,
    ): Boolean = entryCount > TranslateLogic.CACHE_MAX_ENTRIES ||
        approxBytes > TRANSLATE_CACHE_MAX_BYTES

    /**
     * 翻译缓存瘦身：从最旧开始删，直到条数与估算字节都不超限。
     * 估算字节 = key+value 的 UTF-8 长度之和（够用，不精确序列化）。
     */
    fun trimTranslateCache(
        cache: Map<String, String>,
    ): LinkedHashMap<String, String> {
        val next = LinkedHashMap(cache)
        fun approxBytes(): Int = next.entries.sumOf {
            it.key.toByteArray(Charsets.UTF_8).size +
                it.value.toByteArray(Charsets.UTF_8).size
        }
        while (next.isNotEmpty() &&
            translateCacheNeedsTrim(next.size, approxBytes())
        ) {
            next.remove(next.keys.first())
        }
        return next
    }

    /** 字节数人读格式（设置页缓存占用显示）。 */
    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }
}
