package com.diga.gecko.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * 浏览器数据层模型与纯逻辑：书签 / 历史 / 设置 / 标签 / 下载。
 * 只依赖 org.json + java.*，不碰 Android，方便 JVM 单元测试。
 * 持久化见 [BrowserStore]。
 */

/** 搜索引擎。template 里 %s 为查询词占位符。 */
enum class SearchEngine(val label: String, private val template: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    BAIDU("百度", "https://www.baidu.com/s?wd=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    ;

    fun searchUrl(query: String): String {
        // 先 encode 再 replace：query 里的 % 会被编成 %25，不会干扰占位符；
        // 不能用 String.format，否则 query 里的 % 会被当格式符。
        val encoded = URLEncoder.encode(query, "UTF-8")
        return template.replace("%s", encoded)
    }
}

data class Bookmark(
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis(),
)

data class HistoryEntry(
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis(),
)

data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val darkTheme: Boolean = false,
    /** 浏览器标识预设名（v0.4.6，见 UserAgentPreset）；旧 desktopMode 已并入。 */
    val userAgentPreset: String = "ANDROID",
    /** 页面文字缩放百分比，100 为默认。 */
    val textZoom: Int = 100,
    /** 广告/跟踪拦截开关（v0.3.0）。 */
    val adBlockEnabled: Boolean = true,
    /** 累计拦截请求数。 */
    val adBlockCount: Long = 0,
    /** 广告拦截放行域名（后缀匹配，页面域或请求域命中都不拦）。 */
    val adAllowlist: List<String> = emptyList(),
    /** 订阅自动更新间隔小时，0 = 关闭。 */
    val subscriptionAutoUpdateHours: Int = 0,
    /** Linkding 地址（用户自填，不硬编码）。 */
    val linkdingUrl: String = "",
    /** Linkding token 的 Keystore 加密密文（Base64），不明文保存。 */
    val linkdingTokenCipher: String = "",
    /** 「一直翻译」域名名单（v0.3.4）：名单内网站打开自动翻译。 */
    val autoTranslateDomains: List<String> = emptyList(),
    /** 隐藏翻译悬浮按键的域名名单（v0.3.4）。 */
    val translateFabHiddenDomains: List<String> = emptyList(),
    /** 翻译悬浮按键旧版贴边侧（v0.3.6 起自由拖动，仅作未拖动时的默认位置）。 */
    val translateFabRight: Boolean = true,
    /** 翻译悬浮按键横向位置比例 0..1（v0.3.6 自由拖动）；-1=未拖动过，用默认边距位。 */
    val translateFabXFraction: Float = -1f,
    /** 翻译悬浮按键纵向位置比例 0..1。 */
    val translateFabYFraction: Float = 0.75f,
    /** VPN 悬浮图标旧版贴边侧，默认与翻译键同侧（v0.3.5；v0.3.6 起仅作默认位置）。 */
    val vpnFabRight: Boolean = true,
    /** VPN 悬浮图标横向位置比例 0..1（v0.3.6 自由拖动）；-1=未拖动过，用默认边距位。 */
    val vpnFabXFraction: Float = -1f,
    /** VPN 悬浮图标纵向位置比例 0..1，默认在翻译键上方不重叠。 */
    val vpnFabYFraction: Float = 0.62f,
    /** 代理页本地导入节点分组是否展开（v0.2.4，默认展开，状态记住）。 */
    val localNodesExpanded: Boolean = true,
    /** 每站点文字缩放百分比（v0.2.8，host 小写 -> 百分比）；无记录跟随全局 textZoom。 */
    val siteTextZoom: Map<String, Int> = emptyMap(),
    /** 下拉刷新开关（v0.2.10，默认开；老数据无字段按开处理）。 */
    val pullRefreshEnabled: Boolean = true,
    /** 主页壁纸轮换开关（v0.2.14，默认开；关=纯白/纯黑主页）。 */
    val wallpaperEnabled: Boolean = true,
    /** 壁纸来源：BING=必应每日一图，CUSTOM=相册自选（v0.2.14）。 */
    val wallpaperMode: String = "BING",
    /** 上次尝试拉必应壁纸的日期 yyyyMMdd，失败当天不重试。 */
    val wallpaperAttemptDate: String = "",
    /** 当前必应壁纸日期 yyyyMMdd（缓存文件名据此）。 */
    val wallpaperDate: String = "",
    /** 手动换一张的必应 idx（0=今天，往前翻轮换）。 */
    val wallpaperManualIdx: Int = 0,
)

/** 主页快捷方式（v0.3.0 起可编辑持久化）。 */
data class HomeShortcut(
    val id: String,
    val title: String,
    val url: String,
)

/** 一个标签页的持久化记录。无痕标签不落盘（见 [BrowserDataLogic.serializeTabs]）。 */
data class TabRecord(
    val id: String,
    val url: String,
    val title: String = "",
    val incognito: Boolean = false,
)

/**
 * 一条下载记录。[status] 取 "RUNNING" / "PAUSED" / "DONE" / "FAILED"。
 * [totalBytes] 为 -1 表示总大小未知；[localUri] 为落盘后的文件 URI 字符串，未完成时为 null。
 */
data class DownloadRecord @JvmOverloads constructor(
    val id: String,
    val fileName: String,
    val url: String,
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val status: String = "RUNNING",
    val createdAt: Long = System.currentTimeMillis(),
    val localUri: String? = null,
    val mimeType: String? = null,
    /** 失败原因（不含订阅/节点链接等敏感内容），成功为 null。 */
    val error: String? = null,
    /** 实时网速（字节/秒，滑动平均，v0.4.3）；仅运行中有效，不持久化。 */
    val speedBytesPerSec: Long = 0,
    /** v0.2.17 续传版本校验：服务器 ETag / Last-Modified，源文件
     *  变化时从头下不拼坏文件。老数据无此字段为 null。 */
    val etag: String? = null,
    val lastModified: String? = null,
    /** v0.2.22 下载类型：HTTP 普通下载 / BT 磁力种子。老数据为 HTTP。 */
    val kind: String = "HTTP",
    /** v0.2.22 BT 线路：NODE 走节点（默认）/ DIRECT 直连。 */
    val btRoute: String = "NODE",
    /** v0.2.22 BT infohash（小写 hex），HTTP 为 null。 */
    val infoHash: String? = null,
    /** v0.2.22 BT 保存目录绝对路径，HTTP 为 null。 */
    val saveDir: String? = null,
) {
    companion object {
        const val STATUS_RUNNING = "RUNNING"
        const val STATUS_DONE = "DONE"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_PAUSED = "PAUSED"
        /** v0.2.22 BT 下载完成做种中。 */
        const val STATUS_SEEDING = "SEEDING"
    }
}

/** 浏览器全部可持久化状态，[BrowserStore] 一次 load/save 一个。 */
data class BrowserState(
    val bookmarks: List<Bookmark> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val settings: BrowserSettings = BrowserSettings(),
    val tabs: List<TabRecord> = emptyList(),
    val activeTabId: String? = null,
    val downloads: List<DownloadRecord> = emptyList(),
    /** 主页快捷方式；null 表示老版本数据未迁移（用默认列表），空列表表示用户删光了。 */
    val shortcuts: List<HomeShortcut>? = null,
    /** 最近关闭的标签（最新在前，上限 10，无痕不记）。 */
    val recentlyClosed: List<TabRecord> = emptyList(),
)

/** 无副作用的纯逻辑：历史/书签增删、标签序列化。 */
object BrowserDataLogic {

    const val HISTORY_CAP = 500

    /**
     * 把一条访问记入历史（最新在最前）。
     * 只记 http/https，其他 scheme（about:、data:、file: 等）原样返回不记；
     * 同 URL 的旧记录去掉，新记录移到最前；超过 [cap] 截断尾部。
     */
    fun addHistory(
        history: List<HistoryEntry>,
        entry: HistoryEntry,
        cap: Int = HISTORY_CAP,
    ): List<HistoryEntry> {
        val url = entry.url.trim()
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return history
        }
        val normalized = if (url == entry.url) entry else entry.copy(url = url)
        return (listOf(normalized) + history.filter { it.url != normalized.url }).take(cap)
    }

    /** 已收藏同 URL 则移除（取消收藏），否则加到最前。title 为空时用 url 兜底。 */
    fun toggleBookmark(
        bookmarks: List<Bookmark>,
        title: String,
        url: String,
    ): List<Bookmark> {
        return if (bookmarks.any { it.url == url }) {
            bookmarks.filter { it.url != url }
        } else {
            listOf(Bookmark(title = title.ifBlank { url }, url = url)) + bookmarks
        }
    }

    fun isBookmarked(bookmarks: List<Bookmark>, url: String): Boolean =
        bookmarks.any { it.url == url }

    /**
     * 校验并规范化书签编辑输入（v0.3.4）：网址缺 scheme 时补 https://，
     * 必须能解析出带点的主机名；标题为空用网址兜底。非法返回 null。
     */
    fun validateBookmarkInput(title: String, url: String): Bookmark? {
        var normalized = url.trim()
        if (normalized.isEmpty() || normalized.any { it.isWhitespace() }) return null
        if (!normalized.startsWith("http://", true) &&
            !normalized.startsWith("https://", true)
        ) {
            if (normalized.contains("://")) return null
            normalized = "https://$normalized"
        }
        val host = runCatching { java.net.URI(normalized).host }.getOrNull()
            ?.lowercase() ?: return null
        if (host.isBlank() || (!host.contains('.') && host != "localhost")) {
            return null
        }
        if (!host.all { it.isLetterOrDigit() || it == '-' || it == '.' }) {
            return null
        }
        return Bookmark(
            title = title.trim().ifBlank { normalized },
            url = normalized,
        )
    }

    /**
     * 编辑书签保存：按原 URL 定位替换标题/网址（保留创建时间与位置）；
     * 改后网址与另一条书签重复时删掉那条旧的，避免两条同 URL。
     * 输入非法或原书签不存在时原样返回。
     */
    fun updateBookmark(
        bookmarks: List<Bookmark>,
        originalUrl: String,
        title: String,
        url: String,
    ): List<Bookmark> {
        val validated = validateBookmarkInput(title, url) ?: return bookmarks
        val index = bookmarks.indexOfFirst { it.url == originalUrl }
        if (index < 0) return bookmarks
        val updated = validated.copy(createdAt = bookmarks[index].createdAt)
        return bookmarks.mapIndexedNotNull { i, bookmark ->
            when {
                i == index -> updated
                bookmark.url == updated.url -> null
                else -> bookmark
            }
        }
    }

    /** 手动添加书签：校验输入，同 URL 已存在时更新其标题并移到最前。非法返回原列表。 */
    fun addBookmark(
        bookmarks: List<Bookmark>,
        title: String,
        url: String,
    ): List<Bookmark> {
        val validated = validateBookmarkInput(title, url) ?: return bookmarks
        return listOf(validated) + bookmarks.filter { it.url != validated.url }
    }

    /**
     * 标签序列化为 JSON 字符串：{"tabs":[...],"activeTabId":...}。
     * 无痕标签不写入；[activeTabId] 若指向无痕标签（或不存在），
     * 改写为第一个普通标签的 id，没有普通标签则写 null。
     */
    fun serializeTabs(tabs: List<TabRecord>, activeTabId: String?): String {
        val normal = tabs.filter { !it.incognito }
        val active = normal.firstOrNull { it.id == activeTabId }?.id
            ?: normal.firstOrNull()?.id
        val root = JSONObject().apply {
            put(
                "tabs",
                JSONArray().apply {
                    normal.forEach { tab ->
                        put(
                            JSONObject().apply {
                                put("id", tab.id)
                                put("url", tab.url)
                                put("title", tab.title)
                                put("incognito", false)
                            },
                        )
                    }
                },
            )
            put("activeTabId", active ?: JSONObject.NULL)
        }
        return root.toString()
    }

    /**
     * [serializeTabs] 的逆操作。任何解析失败都返回 空列表 to null，不抛异常。
     * 容错：缺字段用默认值，id 为空的条目跳过，标了 incognito 的条目过滤掉，
     * activeTabId 不在标签列表里时回退到第一个标签（无标签则 null）。
     */
    fun parseTabs(json: String): Pair<List<TabRecord>, String?> {
        return runCatching {
            val root = JSONObject(json)
            val arr = root.optJSONArray("tabs") ?: JSONArray()
            val tabs = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("incognito", false)) continue
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    add(
                        TabRecord(
                            id = id,
                            url = obj.optString("url"),
                            title = obj.optString("title"),
                            incognito = false,
                        ),
                    )
                }
            }
            val storedActive = root.optString("activeTabId").takeIf { it.isNotBlank() }
            val active = tabs.firstOrNull { it.id == storedActive }?.id
                ?: tabs.firstOrNull()?.id
            tabs to active
        }.getOrDefault(emptyList<TabRecord>() to null)
    }

    /** 默认主页快捷方式（v0.2.x 写死的那 8 个，迁移为可编辑列表的初始值）。 */
    /** v0.4.1：初始化推荐网站只留 Google（已有用户自定义不删除）。 */
    val DEFAULT_SHORTCUTS: List<HomeShortcut> = listOf(
        HomeShortcut("default-google", "Google", "https://www.google.com"),
    )

    /** 快捷方式迁移：null（老数据）用默认列表；已迁移（含空列表）原样返回，不重复添加。 */
    fun migrateShortcuts(stored: List<HomeShortcut>?): List<HomeShortcut> =
        stored ?: DEFAULT_SHORTCUTS

    /** 添加/更新快捷方式（同 id 替换，同 URL 不重复添加）。 */
    fun upsertShortcut(
        shortcuts: List<HomeShortcut>,
        shortcut: HomeShortcut,
    ): List<HomeShortcut> {
        val byId = shortcuts.indexOfFirst { it.id == shortcut.id }
        if (byId >= 0) {
            return shortcuts.toMutableList().also { it[byId] = shortcut }
        }
        if (shortcuts.any { it.url == shortcut.url }) return shortcuts
        return shortcuts + shortcut
    }

    fun removeShortcut(shortcuts: List<HomeShortcut>, id: String): List<HomeShortcut> =
        shortcuts.filter { it.id != id }

    /** 规范化用户输入的规则域名：去 scheme/路径/端口/通配符，转小写；非法返回 null。 */
    fun normalizeRuleDomain(input: String): String? {
        var d = input.trim().lowercase()
        if (d.isEmpty()) return null
        d = d.removePrefix("*.").removePrefix(".")
        if (d.contains("://")) d = d.substringAfter("://")
        d = d.substringBefore('/').substringBefore('?').substringBefore('#')
        d = d.substringBefore(':').trim().trimEnd('.')
        if (d.isEmpty() || !d.contains('.')) return null
        if (!d.all { it.isLetterOrDigit() || it == '-' || it == '.' }) return null
        if (d.startsWith(".") || d.endsWith(".") || d.contains("..")) return null
        return d
    }

    /** 地址栏联想：历史+书签里标题/URL 包含输入词的，去重、书签优先、限量。 */
    fun suggestions(
        query: String,
        history: List<HistoryEntry>,
        bookmarks: List<Bookmark>,
        limit: Int = 8,
    ): List<Pair<String, String>> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val seen = mutableSetOf<String>()
        val out = mutableListOf<Pair<String, String>>()
        for (b in bookmarks) {
            if (b.title.lowercase().contains(q) || b.url.lowercase().contains(q)) {
                if (seen.add(b.url)) out += b.title to b.url
            }
        }
        for (h in history) {
            if (h.title.lowercase().contains(q) || h.url.lowercase().contains(q)) {
                if (seen.add(h.url)) out += h.title to h.url
            }
            if (out.size >= limit) break
        }
        return out.take(limit)
    }

    /** 记录最近关闭标签：无痕不记，同 URL 去重，上限 10。 */
    fun pushRecentlyClosed(
        closed: List<TabRecord>,
        tab: TabRecord,
        cap: Int = 10,
    ): List<TabRecord> {
        if (tab.incognito || tab.url.isBlank()) return closed
        return (listOf(tab) + closed.filter { it.url != tab.url }).take(cap)
    }
}
