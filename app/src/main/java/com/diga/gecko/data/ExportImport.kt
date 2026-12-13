package com.diga.gecko.data

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 数据导出 / 导入纯逻辑（v0.2.18）。
 *
 * 只做「数据模型 <-> 字符串」的转换与合并，不碰 Android、不做文件 IO：
 * 文件读写由 UI 用 SAF（Storage Access Framework）完成，本文件只收发 String。
 * 只依赖 org.json + java.*，可在 JVM 上直接单测。
 *
 * 输入输出全部用现有模型：[BrowserState]（browser.json 的内容）与
 * [NodeStore.State]（nodes.json 的内容），不另发明平行模型。
 *
 * 全量导出格式（JSON，UTF-8）：
 * ```
 * {
 *   "magic": "ZZ-EXPORT",
 *   "formatVersion": 1,
 *   "exportedAt": 1760000000000,          // 毫秒时间戳
 *   "appVersion": "0.2.18",
 *   "checksum": "<sha256 hex>",           // 见下
 *   "payload": {
 *     "browser": { ... },                 // 键名与 browser.json 一致（无 downloads）
 *     "nodes":   { ... },                 // 键名与 nodes.json 一致（无 systemEnabled）
 *     "customWallpaperBase64": "..."      // 可选：相册自选壁纸图（UI 读文件传入）
 *   }
 * }
 * ```
 * checksum = SHA-256(去掉 checksum 字段后整个根对象的规范化序列化)，
 * 规范化 = 对象键排序、数组保序、数字统一格式（见 canonicalize）。
 * 因此文件被重新排版 / 改缩进仍能验过，改任何数据都会验不过。
 * 导入时先验 magic / 版本 / checksum，全部通过才解析数据；
 * 任一失败抛 [ExportImportException]，不产生半成品数据，UI 不应落盘。
 *
 * 包含（可恢复数据）：
 * - 书签、历史（上限 [BrowserDataLogic.HISTORY_CAP]）、主页快捷方式（含顺序，
 *   null=未迁移 与 空列表=删光 的区别保留）、普通标签与当前标签、最近关闭标签
 * - 全部设置（含壁纸选择：开关/来源/必应日期与手动 idx；相册壁纸图可选带上）
 * - 节点（含 rawLink 与 outboundJson，即含密钥）、订阅（含订阅链接）
 * - 两侧（浏览器/系统）节点选择、国内/国外节点、路由模式、链式代理开关、
 *   订阅总开关、每节点累计流量
 *
 * 不包含（格式里根本没有这些字段）：
 * - Cookie / 网站登录状态 / 密码 / 自动填充（在 Gecko 配置目录里，不导出）
 * - 无痕标签（导出与导入两端都过滤）
 * - 下载记录与下载文件（记录里的 localUri 是本机路径，换机无意义；
 *   导入合并/覆盖都保留当前设备的下载记录，不清空）
 * - Linkding 地址与 token 密文（密文绑本机 Keystore，换机解不开；
 *   导入时保留当前设备的值）
 * - 系统代理开关意图 systemEnabled 与浏览器代理开关（运行时状态，不是数据；
 *   导入不自动开/关代理，由 UI 决定是否重启内核）
 * - 必应壁纸缓存图（可重新拉取，只带选择）、favicon/翻译/广告规则缓存、日志、
 *   本机随机端口等 SharedPreferences
 *
 * 维护提醒：[BrowserSettings] / [BrowserState] / [NodeStore.State] 新增字段时，
 * 必须同步本文件的序列化与解析，否则新字段不会被导出（旧文件导入则用默认值）。
 */
object ExportImport {

    /** 全量导出文件标识，导入时先验这个。 */
    const val MAGIC = "ZZ-EXPORT"

    /** 当前写出的格式版本。 */
    const val FORMAT_VERSION = 1

    /** 本版能导入的最高格式版本；高于此明确报错，不猜、不半导入。 */
    const val MAX_SUPPORTED_FORMAT_VERSION = 1

    const val MIME_JSON = "application/json"
    const val MIME_HTML = "text/html"

    /** 导入文本上限（字符数）：防把超大文件读进内存。含壁纸图时约 11M 字符。 */
    const val MAX_IMPORT_CHARS = 32 * 1024 * 1024

    /** 相册壁纸 Base64 上限（原图上限 8MB，Base64 后约 11M 字符）。 */
    const val MAX_WALLPAPER_BASE64_CHARS = 12 * 1024 * 1024

    // ---- 给 UI 直接显示的文案 ----

    /** 节点含密钥警告：导出前必须让用户看到。 */
    const val SECRET_WARNING =
        "导出文件包含节点密钥和订阅链接，拿到这个文件的人就能使用你的节点。" +
            "请妥善保管，不要发给别人，也不要上传到公开的地方。"

    /** 不含登录态说明：导出/导入界面都建议显示。 */
    const val NO_COOKIES_NOTICE =
        "导出不包含 Cookie 和网站登录状态，导入后需要重新登录各个网站。"

    /** 覆盖导入警告。 */
    const val OVERWRITE_WARNING =
        "覆盖导入会用文件里的数据替换当前的书签、历史、节点和设置，" +
            "当前数据将无法恢复（导入前会自动备份一份）。"

    /** 包含清单（UI 说明用）。 */
    const val EXPORT_INCLUDES =
        "包含：书签、历史、主页快捷方式、标签、全部设置（含壁纸选择）、" +
            "节点、订阅、节点选择与路由模式。"

    /** 不包含清单（UI 说明用）。 */
    const val EXPORT_EXCLUDES =
        "不包含：Cookie 与登录状态、密码、无痕标签、下载文件。"

    // ---- 类型 ----

    /**
     * 一份已解析的全量导出数据。
     * [nodeState] 的 systemEnabled 恒为 false（格式里没有此字段），
     * 真正生效的值由 [applyImport] 用当前设备的开关意图填充；
     * [browser] 的 downloads 恒为空（同理，[applyImport] 保留当前下载记录）。
     * [customWallpaperBase64] 为 null 表示文件里没有相册壁纸图。
     */
    data class ExportBundle(
        val browser: BrowserState,
        val nodeState: NodeStore.State,
        val customWallpaperBase64: String? = null,
        val exportedAt: Long = 0,
        val appVersion: String = "",
        val formatVersion: Int = FORMAT_VERSION,
    )

    /** 导入确认弹窗用的摘要（[preview] 生成）。 */
    data class ImportPreview(
        val exportedAt: Long,
        val appVersion: String,
        val formatVersion: Int,
        val bookmarkCount: Int,
        val historyCount: Int,
        val shortcutCount: Int,
        val tabCount: Int,
        val nodeCount: Int,
        val subscriptionCount: Int,
        val hasCustomWallpaper: Boolean,
    )

    enum class MergeStrategy { MERGE, OVERWRITE }

    /**
     * 导入计数。MERGE 时 added = 相对当前数据新加入的条数、
     * skippedDuplicate = 因与现有（或文件内）重复而跳过的条数；
     * OVERWRITE 时 added = 导入后该类数据的条数、
     * skippedDuplicate = 文件内重复被去掉的条数。
     */
    data class ImportStats(
        val bookmarksAdded: Int = 0,
        val bookmarksSkippedDuplicate: Int = 0,
        val historyAdded: Int = 0,
        val shortcutsAdded: Int = 0,
        val nodesAdded: Int = 0,
        val nodesSkippedDuplicate: Int = 0,
        val subscriptionsAdded: Int = 0,
        val subscriptionsSkippedDuplicate: Int = 0,
    )

    /**
     * [applyImport] 的结果：UI 把 [browser] / [nodeState] 整体落盘即可
     * （下载记录与系统代理开关已按当前设备保留）。
     * [customWallpaperBase64] 非 null 时 UI 应把解码后的图片写回
     * filesDir/wallpaper-custom/custom.jpg；为 null 表示不要动现有壁纸文件。
     */
    data class MergeResult(
        val browser: BrowserState,
        val nodeState: NodeStore.State,
        val customWallpaperBase64: String?,
        val strategy: MergeStrategy,
        val stats: ImportStats,
    )

    /** 书签合并结果（全量导入与 HTML 导入共用）。 */
    data class BookmarkMergeResult(
        val bookmarks: List<Bookmark>,
        val added: Int,
        val skippedDuplicate: Int,
    )

    /**
     * HTML 书签解析结果。[skipped] = 非 http/https 或无链接被跳过的条数；
     * [duplicates] = 文件内同 URL 重复被去掉的条数。
     */
    data class HtmlImportResult(
        val bookmarks: List<Bookmark>,
        val skipped: Int,
        val duplicates: Int,
    )

    enum class ImportError {
        /** 不是 zz 导出文件（magic 不对或根本不是 JSON 对象）。 */
        NOT_ZZ_EXPORT,

        /** 文件由更新版本导出，本版读不了。 */
        TOO_NEW_VERSION,

        /** checksum 对不上：文件损坏或被改过。 */
        CHECKSUM_MISMATCH,

        /** 结构损坏：字段类型不对、节点数据非法等。 */
        CORRUPT,

        /** 文件过大。 */
        TOO_LARGE,
    }

    /** 导入失败。message 是可直接显示给用户的中文说明（不含节点/订阅内容）。 */
    class ExportImportException(
        val error: ImportError,
        message: String,
    ) : Exception(message)

    private fun fail(error: ImportError, message: String): Nothing =
        throw ExportImportException(error, message)

    // ---- 全量导出 ----

    /**
     * 把当前全部可恢复数据打包成导出文件内容（JSON 字符串）。
     * [customWallpaperBase64] 由 UI 读取相册壁纸文件后 Base64 编码传入
     * （没有自选壁纸或不想带图时传 null）；格式非法抛 IllegalArgumentException。
     * 无痕标签、下载记录、Linkding 字段、systemEnabled 不写入（见类注释）。
     */
    @JvmOverloads
    fun exportFull(
        browser: BrowserState,
        nodeState: NodeStore.State,
        appVersion: String,
        exportedAt: Long = System.currentTimeMillis(),
        customWallpaperBase64: String? = null,
    ): String {
        val wallpaper = customWallpaperBase64?.let { normalizeBase64(it) }
        require(customWallpaperBase64 == null || wallpaper != null) {
            "壁纸图片数据格式不正确"
        }
        val payload = JSONObject().apply {
            put("browser", browserToJson(browser))
            // 复用 nodes.json 的序列化，保证键名与落盘格式一致；再摘掉运行时开关
            put("nodes", NodeStore.toJson(nodeState).apply {
                remove("systemEnabled")
                // darkTheme 以 BrowserSettings 为准（NodeStore 里的同名字段是旧遗留）
                put("darkTheme", browser.settings.darkTheme)
            })
            if (wallpaper != null) put("customWallpaperBase64", wallpaper)
        }
        val root = JSONObject().apply {
            put("magic", MAGIC)
            put("formatVersion", FORMAT_VERSION)
            put("exportedAt", exportedAt)
            put("appVersion", appVersion)
            put("payload", payload)
        }
        root.put("checksum", sha256Hex(canonicalize(root)))
        return root.toString(2)
    }

    // ---- 全量导入：解析 ----

    /**
     * 解析并校验导出文件。成功返回完整 [ExportBundle]；
     * 失败抛 [ExportImportException] 且不产生任何半成品数据。
     * 校验顺序：大小 -> JSON 结构 -> magic -> 版本 -> checksum -> 数据合法性。
     * 未知字段忽略（同 formatVersion 内的向前兼容），缺失的段落按空数据处理。
     */
    fun parseFull(text: String): ExportBundle {
        if (text.length > MAX_IMPORT_CHARS) {
            fail(ImportError.TOO_LARGE, "文件太大，不像是 zz 的导出文件。")
        }
        val cleaned = text.trim().removePrefix("\uFEFF").trim()
        val root = runCatching { JSONObject(cleaned) }.getOrElse {
            fail(ImportError.NOT_ZZ_EXPORT, "这个文件不是 zz 的导出文件。")
        }
        if (root.optString("magic") != MAGIC) {
            fail(ImportError.NOT_ZZ_EXPORT, "这个文件不是 zz 的导出文件。")
        }
        val versionRaw = root.opt("formatVersion")
        if (versionRaw !is Number ||
            versionRaw.toDouble() != versionRaw.toInt().toDouble()
        ) {
            fail(ImportError.CORRUPT, "导出文件已损坏（版本号不对）。")
        }
        val version = versionRaw.toInt()
        if (version > MAX_SUPPORTED_FORMAT_VERSION) {
            fail(
                ImportError.TOO_NEW_VERSION,
                "这个文件由更新版本的 zz 导出（格式版本 $version），" +
                    "请先升级 zz 再导入。",
            )
        }
        if (version < 1) {
            fail(ImportError.CORRUPT, "导出文件已损坏（版本号不对）。")
        }
        val checksum = root.optString("checksum").trim().lowercase()
        if (!checksum.matches(Regex("[0-9a-f]{64}"))) {
            fail(
                ImportError.CHECKSUM_MISMATCH,
                "导出文件已损坏（缺少完整性校验值），没有导入任何数据。",
            )
        }
        val actual = sha256Hex(
            canonicalize(JSONObject(root.toString()).apply { remove("checksum") }),
        )
        val ok = MessageDigest.isEqual(
            actual.toByteArray(Charsets.UTF_8),
            checksum.toByteArray(Charsets.UTF_8),
        )
        if (!ok) {
            fail(
                ImportError.CHECKSUM_MISMATCH,
                "导出文件已损坏或被修改过（校验不通过），没有导入任何数据。",
            )
        }
        val exportedAt = root.optLong("exportedAt", 0)
        if (exportedAt <= 0) {
            fail(ImportError.CORRUPT, "导出文件已损坏（导出时间不对）。")
        }
        val payload = root.optJSONObject("payload")
            ?: fail(ImportError.CORRUPT, "导出文件已损坏（没有数据内容）。")

        val browserSection = sectionObject(payload, "browser")
        val nodesSection = sectionObject(payload, "nodes")
        val browser = if (browserSection == null) {
            BrowserState()
        } else {
            browserFromJson(browserSection)
        }
        val nodeState = if (nodesSection == null) {
            NodeStore.State()
        } else {
            nodesFromJson(nodesSection)
        }
        val wallpaperRaw = payload.opt("customWallpaperBase64")
        val wallpaper = when {
            wallpaperRaw == null || wallpaperRaw === JSONObject.NULL -> null
            wallpaperRaw is String -> normalizeBase64(wallpaperRaw)
                ?: fail(ImportError.CORRUPT, "导出文件已损坏（壁纸图片数据不对）。")
            else -> fail(ImportError.CORRUPT, "导出文件已损坏（壁纸图片数据不对）。")
        }
        return ExportBundle(
            browser = browser,
            // darkTheme 统一以设置里为准；systemEnabled 格式里没有，恒 false
            nodeState = nodeState.copy(
                darkTheme = browser.settings.darkTheme,
                systemEnabled = false,
            ),
            customWallpaperBase64 = wallpaper,
            exportedAt = exportedAt,
            appVersion = root.optString("appVersion"),
            formatVersion = version,
        )
    }

    /** 生成导入确认摘要。 */
    fun preview(bundle: ExportBundle): ImportPreview = ImportPreview(
        exportedAt = bundle.exportedAt,
        appVersion = bundle.appVersion,
        formatVersion = bundle.formatVersion,
        bookmarkCount = bundle.browser.bookmarks.size,
        historyCount = bundle.browser.history.size,
        shortcutCount = bundle.browser.shortcuts?.size ?: 0,
        tabCount = bundle.browser.tabs.size,
        nodeCount = bundle.nodeState.nodes.size,
        subscriptionCount = bundle.nodeState.subscriptions.size,
        hasCustomWallpaper = bundle.customWallpaperBase64 != null,
    )

    /** SHA-256 十六进制（小写）。公开出来方便 UI/测试复用。 */
    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * JSON 规范化序列化：对象键按字典序、数组保序、字符串标准转义、
     * 数字统一（整数去小数点、小数去尾零）。同一数据无论键顺序/缩进如何，
     * 规范化结果一致，checksum 据此计算。
     */
    internal fun canonicalize(value: Any?): String {
        val sb = StringBuilder()
        writeCanonical(value, sb)
        return sb.toString()
    }

    private fun writeCanonical(value: Any?, sb: StringBuilder) {
        when (value) {
            null, JSONObject.NULL -> sb.append("null")
            is JSONObject -> {
                sb.append('{')
                val keys = value.keys().asSequence().toList().sorted()
                keys.forEachIndexed { i, key ->
                    if (i > 0) sb.append(',')
                    sb.append(JSONObject.quote(key)).append(':')
                    writeCanonical(value.opt(key), sb)
                }
                sb.append('}')
            }
            is JSONArray -> {
                sb.append('[')
                for (i in 0 until value.length()) {
                    if (i > 0) sb.append(',')
                    writeCanonical(value.opt(i), sb)
                }
                sb.append(']')
            }
            is String -> sb.append(JSONObject.quote(value))
            is Boolean -> sb.append(value.toString())
            is Number -> sb.append(canonicalNumber(value))
            else -> sb.append(JSONObject.quote(value.toString()))
        }
    }

    private fun canonicalNumber(n: Number): String {
        val d = n.toDouble()
        if (d.isNaN() || d.isInfinite()) return "0"
        // 整数（含 1.0 这类）统一写整数形式，避开 Integer/Long/Double 的写法差异
        if (d == Math.floor(d) && Math.abs(d) < 9.007199254740992E15) {
            return d.toLong().toString()
        }
        return BigDecimal.valueOf(d).stripTrailingZeros().toPlainString()
    }

    /** 校验并规范化 Base64（去空白）；非法或超长返回 null。 */
    private fun normalizeBase64(raw: String): String? {
        val s = raw.filterNot { it.isWhitespace() }
        if (s.isEmpty() || s.length > MAX_WALLPAPER_BASE64_CHARS) return null
        if (s.length % 4 != 0) return null
        val pad = s.takeLastWhile { it == '=' }.length
        if (pad > 2) return null
        val body = if (pad == 0) s else s.dropLast(pad)
        if (!body.all { it.isLetterOrDigit() || it == '+' || it == '/' }) {
            return null
        }
        return s
    }

    /** 取 payload 里的段落对象：缺失返回 null，类型不对算损坏。 */
    private fun sectionObject(payload: JSONObject, key: String): JSONObject? {
        if (!payload.has(key) || payload.isNull(key)) return null
        return payload.optJSONObject(key)
            ?: fail(ImportError.CORRUPT, "导出文件已损坏（$key 段落不对）。")
    }

    /** 取段落里的数组：缺失返回 null，类型不对算损坏。 */
    private fun sectionArray(obj: JSONObject, key: String): JSONArray? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.optJSONArray(key)
            ?: fail(ImportError.CORRUPT, "导出文件已损坏（$key 段落不对）。")
    }

    // ---- BrowserState <-> JSON（键名与 browser.json 一致，无 downloads）----

    private fun browserToJson(state: BrowserState): JSONObject {
        val s = state.settings
        return JSONObject().apply {
            put("bookmarks", JSONArray().apply {
                state.bookmarks.forEach { b ->
                    put(JSONObject().apply {
                        put("title", b.title)
                        put("url", b.url)
                        put("createdAt", b.createdAt)
                    })
                }
            })
            put("history", JSONArray().apply {
                state.history.take(BrowserDataLogic.HISTORY_CAP).forEach { h ->
                    put(JSONObject().apply {
                        put("title", h.title)
                        put("url", h.url)
                        put("visitedAt", h.visitedAt)
                    })
                }
            })
            put("settings", JSONObject().apply {
                put("searchEngine", s.searchEngine.name)
                put("darkTheme", s.darkTheme)
                put("userAgentPreset", s.userAgentPreset)
                put("textZoom", s.textZoom)
                put("adBlockEnabled", s.adBlockEnabled)
                put("adBlockCount", s.adBlockCount)
                put("adAllowlist", stringArray(s.adAllowlist))
                put("subscriptionAutoUpdateHours", s.subscriptionAutoUpdateHours)
                // linkdingUrl / linkdingTokenCipher 不导出（见类注释）
                put("autoTranslateDomains", stringArray(s.autoTranslateDomains))
                put(
                    "translateFabHiddenDomains",
                    stringArray(s.translateFabHiddenDomains),
                )
                put("translateFabRight", s.translateFabRight)
                put("translateFabXFraction", s.translateFabXFraction.toDouble())
                put("translateFabYFraction", s.translateFabYFraction.toDouble())
                put("vpnFabRight", s.vpnFabRight)
                put("vpnFabXFraction", s.vpnFabXFraction.toDouble())
                put("vpnFabYFraction", s.vpnFabYFraction.toDouble())
                put("localNodesExpanded", s.localNodesExpanded)
                put("siteTextZoom", JSONObject().apply {
                    s.siteTextZoom.forEach { (host, percent) -> put(host, percent) }
                })
                put("pullRefreshEnabled", s.pullRefreshEnabled)
                put("wallpaperEnabled", s.wallpaperEnabled)
                put("wallpaperMode", s.wallpaperMode)
                put("wallpaperAttemptDate", s.wallpaperAttemptDate)
                put("wallpaperDate", s.wallpaperDate)
                put("wallpaperManualIdx", s.wallpaperManualIdx)
            })
            // 标签：无痕不导出；当前标签若是无痕则改指第一个普通标签
            val normalTabs = state.tabs.filter { !it.incognito }
            put("tabs", JSONArray().apply {
                normalTabs.forEach { tab ->
                    put(JSONObject().apply {
                        put("id", tab.id)
                        put("url", tab.url)
                        put("title", tab.title)
                    })
                }
            })
            val active = normalTabs.firstOrNull { it.id == state.activeTabId }?.id
                ?: normalTabs.firstOrNull()?.id
            put("activeTabId", active ?: JSONObject.NULL)
            // shortcuts 为 null（未迁移）时不写字段，保留与空列表的区别
            state.shortcuts?.let { shortcuts ->
                put("shortcuts", JSONArray().apply {
                    shortcuts.forEach { sc ->
                        put(JSONObject().apply {
                            put("id", sc.id)
                            put("title", sc.title)
                            put("url", sc.url)
                        })
                    }
                })
            }
            put("recentlyClosed", JSONArray().apply {
                state.recentlyClosed.filter { !it.incognito }.take(10)
                    .forEach { tab ->
                        put(JSONObject().apply {
                            put("id", tab.id)
                            put("url", tab.url)
                            put("title", tab.title)
                        })
                    }
            })
        }
    }

    private fun stringArray(list: List<String>): JSONArray =
        JSONArray().apply { list.forEach { put(it) } }

    private fun browserFromJson(root: JSONObject): BrowserState {
        val bookmarks = parseBookmarkArray(sectionArray(root, "bookmarks"))
        val history = parseHistoryArray(sectionArray(root, "history"))
        val settingsObj = sectionObject(root, "settings")
        val settings = if (settingsObj == null) {
            BrowserSettings()
        } else {
            settingsFromJson(settingsObj)
        }
        val tabs = parseTabArray(sectionArray(root, "tabs"))
        val storedActive = root.optString("activeTabId")
            .takeIf { it.isNotBlank() }
        val active = tabs.firstOrNull { it.id == storedActive }?.id
            ?: tabs.firstOrNull()?.id
        return BrowserState(
            bookmarks = dedupeBookmarks(bookmarks),
            history = normalizeHistory(history),
            settings = settings,
            tabs = tabs,
            activeTabId = active,
            downloads = emptyList(),
            shortcuts = if (root.has("shortcuts") && !root.isNull("shortcuts")) {
                dedupeShortcuts(parseShortcutArray(sectionArray(root, "shortcuts")))
            } else {
                null
            },
            recentlyClosed = normalizeRecentlyClosed(
                parseTabArray(sectionArray(root, "recentlyClosed")),
            ),
        )
    }

    private fun parseBookmarkArray(arr: JSONArray?): List<Bookmark> {
        if (arr == null) return emptyList()
        if (arr.length() > MAX_BOOKMARKS) {
            fail(ImportError.CORRUPT, "导出文件已损坏（书签数量异常）。")
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isBlank()) continue
                add(
                    Bookmark(
                        title = obj.optString("title").ifBlank { url },
                        url = url,
                        createdAt = obj.optLong("createdAt").coerceAtLeast(0),
                    ),
                )
            }
        }
    }

    private fun parseHistoryArray(arr: JSONArray?): List<HistoryEntry> {
        if (arr == null) return emptyList()
        if (arr.length() > MAX_HISTORY_ENTRIES) {
            fail(ImportError.CORRUPT, "导出文件已损坏（历史数量异常）。")
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isBlank()) continue
                add(
                    HistoryEntry(
                        title = obj.optString("title"),
                        url = url,
                        visitedAt = obj.optLong("visitedAt").coerceAtLeast(0),
                    ),
                )
            }
        }
    }

    private fun parseShortcutArray(arr: JSONArray?): List<HomeShortcut> {
        if (arr == null) return emptyList()
        if (arr.length() > MAX_SHORTCUTS) {
            fail(ImportError.CORRUPT, "导出文件已损坏（快捷方式数量异常）。")
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (url.isBlank()) continue
                add(
                    HomeShortcut(
                        id = obj.optString("id").ifBlank { "shortcut-$i" },
                        title = obj.optString("title").ifBlank { url },
                        url = url,
                    ),
                )
            }
        }
    }

    private fun parseTabArray(arr: JSONArray?): List<TabRecord> {
        if (arr == null) return emptyList()
        if (arr.length() > MAX_TABS) {
            fail(ImportError.CORRUPT, "导出文件已损坏（标签数量异常）。")
        }
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                // 无痕标签永不导入（哪怕文件里被塞了）
                if (obj.optBoolean("incognito", false)) continue
                val id = obj.optString("id").ifBlank { "tab-$i" }
                add(
                    TabRecord(
                        id = id,
                        url = obj.optString("url"),
                        title = obj.optString("title"),
                        incognito = false,
                    ),
                )
            }
        }.let { dedupeTabIds(it) }
    }

    /**
     * 设置解析：容错与取值范围与 BrowserStore.parseSettings 对齐，
     * 差别：linkding 两字段格式里没有，恒为空（applyImport 时保留当前设备的值）；
     * wallpaperAttemptDate 清空——换机后必应缓存不存在，
     * 不清的话「今天已尝试」会挡住当天重新拉取。
     */
    private fun settingsFromJson(obj: JSONObject): BrowserSettings {
        fun fractionX(key: String): Float =
            obj.optDouble(key, -1.0).toFloat().let {
                if (it.isNaN() || it < 0f) -1f else it.coerceAtMost(1f)
            }
        fun fractionY(key: String, default: Double): Float =
            obj.optDouble(key, default).toFloat().let {
                if (it.isNaN()) default.toFloat() else it.coerceIn(0f, 1f)
            }
        return BrowserSettings(
            searchEngine = runCatching {
                SearchEngine.valueOf(obj.optString("searchEngine"))
            }.getOrDefault(SearchEngine.GOOGLE),
            darkTheme = obj.optBoolean("darkTheme", false),
            // 未知预设名原样保留，core 的 fromName 会兜底；过长截断防脏数据
            userAgentPreset = obj.optString("userAgentPreset").trim()
                .take(32).ifBlank { "ANDROID" },
            textZoom = obj.optInt("textZoom", 100).coerceIn(50, 200),
            adBlockEnabled = obj.optBoolean("adBlockEnabled", true),
            adBlockCount = obj.optLong("adBlockCount", 0).coerceAtLeast(0),
            adAllowlist = parseDomainList(obj, "adAllowlist"),
            subscriptionAutoUpdateHours =
                obj.optInt("subscriptionAutoUpdateHours", 0).coerceIn(0, 24 * 30),
            linkdingUrl = "",
            linkdingTokenCipher = "",
            autoTranslateDomains = parseDomainList(obj, "autoTranslateDomains"),
            translateFabHiddenDomains =
                parseDomainList(obj, "translateFabHiddenDomains"),
            translateFabRight = obj.optBoolean("translateFabRight", true),
            translateFabXFraction = fractionX("translateFabXFraction"),
            translateFabYFraction = fractionY("translateFabYFraction", 0.75),
            vpnFabRight = obj.optBoolean("vpnFabRight", true),
            vpnFabXFraction = fractionX("vpnFabXFraction"),
            vpnFabYFraction = fractionY("vpnFabYFraction", 0.62),
            localNodesExpanded = obj.optBoolean("localNodesExpanded", true),
            siteTextZoom = parseSiteTextZoom(sectionObject(obj, "siteTextZoom")),
            pullRefreshEnabled = obj.optBoolean("pullRefreshEnabled", true),
            wallpaperEnabled = obj.optBoolean("wallpaperEnabled", true),
            wallpaperMode = obj.optString("wallpaperMode")
                .takeIf { it == "CUSTOM" } ?: "BING",
            wallpaperAttemptDate = "",
            wallpaperDate = obj.optString("wallpaperDate")
                .takeIf { it.matches(Regex("\\d{8}")) } ?: "",
            wallpaperManualIdx = obj.optInt("wallpaperManualIdx", 0)
                .coerceIn(0, 7),
        )
    }

    private fun parseDomainList(obj: JSONObject, key: String): List<String> {
        val arr = sectionArray(obj, key) ?: return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), MAX_DOMAIN_LIST)) {
                arr.optString(i).trim().take(253)
                    .takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }.distinct()
    }

    private fun parseSiteTextZoom(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        return buildMap {
            val keys = obj.keys()
            while (keys.hasNext() && size < MAX_DOMAIN_LIST) {
                val rawKey = keys.next()
                val host = rawKey.trim().lowercase()
                if (host.isBlank()) continue
                val percent = obj.optInt(rawKey, 0)
                if (percent in 50..200) put(host, percent)
            }
        }
    }

    // ---- NodeStore.State 解析（键名与 nodes.json 一致，无 systemEnabled）----

    /**
     * 节点段落解析。先逐条校验节点合法性（服务器/端口/协议/outboundJson），
     * 有一条非法就整份拒绝——checksum 已保证文件没被改过，
     * 非法只可能是导出端 bug 或伪造文件，宁可报错也不能悄悄丢节点。
     * 校验通过后复用 [NodeStore.fromJson]，再做 id 唯一化与引用修正。
     */
    private fun nodesFromJson(root: JSONObject): NodeStore.State {
        val nodesArr = sectionArray(root, "nodes")
        if (nodesArr != null) {
            if (nodesArr.length() > MAX_NODES) {
                fail(ImportError.CORRUPT, "导出文件已损坏（节点数量异常）。")
            }
            for (i in 0 until nodesArr.length()) {
                val obj = nodesArr.optJSONObject(i)
                    ?: fail(ImportError.CORRUPT, "导出文件已损坏（第 ${i + 1} 个节点不对）。")
                val protocol = obj.optString("protocol")
                val port = obj.optInt("port", -1)
                val outbound = obj.optString("outboundJson")
                val outboundOk = outbound.isNotBlank() &&
                    runCatching { JSONObject(outbound) }.isSuccess
                if (obj.optString("server").isBlank() ||
                    port !in 1..65535 ||
                    Protocol.values().none { it.name == protocol } ||
                    !outboundOk
                ) {
                    fail(
                        ImportError.CORRUPT,
                        "导出文件已损坏（第 ${i + 1} 个节点数据不完整），没有导入任何数据。",
                    )
                }
            }
        }
        val subsArr = sectionArray(root, "subscriptions")
        if (subsArr != null && subsArr.length() > MAX_SUBSCRIPTIONS) {
            fail(ImportError.CORRUPT, "导出文件已损坏（订阅数量异常）。")
        }
        // fromJson 对缺失的 system* 键有迁移逻辑；导出文件里这些键齐全，不会误触发。
        // systemEnabled 不在格式里，fromJson 给 false，applyImport 时换回当前值。
        return normalizeNodeState(NodeStore.fromJson(root))
    }

    /**
     * 节点状态规范化：订阅/节点 id 唯一化（重复 id 的后条改名，不丢数据）、
     * 指向不存在订阅的节点改为手动节点、指向不存在节点的选中项清空、
     * 流量只保留现有节点的且不为负。
     */
    private fun normalizeNodeState(state: NodeStore.State): NodeStore.State {
        val subIds = mutableSetOf<String>()
        val subs = state.subscriptions
            .filter { it.url.isNotBlank() }
            .map { sub ->
                val id = uniqueId(sub.id.ifBlank { "subscription" }, subIds)
                if (id == sub.id) sub else sub.copy(id = id)
            }
        val subIdSet = subs.map { it.id }.toSet()

        val nodeIds = mutableSetOf<String>()
        val nodes = state.nodes.map { node ->
            val id = uniqueId(node.id.ifBlank { "node" }, nodeIds)
            node.copy(
                id = id,
                subscriptionId = node.subscriptionId?.takeIf { it in subIdSet },
            )
        }
        val nodeIdSet = nodes.map { it.id }.toSet()
        fun validSelection(id: String?): String? = id?.takeIf { it in nodeIdSet }
        return state.copy(
            nodes = nodes,
            subscriptions = subs,
            selectedId = validSelection(state.selectedId),
            domesticId = validSelection(state.domesticId),
            foreignId = validSelection(state.foreignId),
            systemSelectedId = validSelection(state.systemSelectedId),
            systemDomesticId = validSelection(state.systemDomesticId),
            systemForeignId = validSelection(state.systemForeignId),
            traffic = state.traffic
                .filterKeys { it in nodeIdSet }
                .mapValues { (_, t) ->
                    NodeStore.Traffic(
                        t.upload.coerceAtLeast(0),
                        t.download.coerceAtLeast(0),
                    )
                },
        )
    }

    /** 在 [used] 里找一个没用过的 id：base、base-imported、base-imported-2...（确定性，方便单测）。 */
    private fun uniqueId(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var candidate = "$base-imported"
        var n = 2
        while (!used.add(candidate)) {
            candidate = "$base-imported-${n++}"
        }
        return candidate
    }

    // ---- 通用规范化 ----

    private fun dedupeBookmarks(bookmarks: List<Bookmark>): List<Bookmark> {
        val seen = mutableSetOf<String>()
        return bookmarks.filter { it.url.isNotBlank() && seen.add(it.url) }
    }

    /** 历史规范化：只留 http/https，同 URL 留最新一条，按时间倒序，上限 HISTORY_CAP。 */
    private fun normalizeHistory(history: List<HistoryEntry>): List<HistoryEntry> {
        val byUrl = LinkedHashMap<String, HistoryEntry>()
        for (entry in history) {
            val url = entry.url.trim()
            if (!isHttpUrl(url)) continue
            val normalized = if (url == entry.url) entry else entry.copy(url = url)
            val old = byUrl[url]
            if (old == null || normalized.visitedAt > old.visitedAt) {
                byUrl[url] = normalized
            }
        }
        return byUrl.values
            .sortedByDescending { it.visitedAt }
            .take(BrowserDataLogic.HISTORY_CAP)
    }

    private fun dedupeShortcuts(shortcuts: List<HomeShortcut>): List<HomeShortcut> {
        val seenUrls = mutableSetOf<String>()
        val usedIds = mutableSetOf<String>()
        return shortcuts
            .filter { it.url.isNotBlank() && seenUrls.add(it.url) }
            .map { sc ->
                val id = uniqueId(sc.id.ifBlank { "shortcut" }, usedIds)
                if (id == sc.id) sc else sc.copy(id = id)
            }
    }

    private fun dedupeTabIds(tabs: List<TabRecord>): List<TabRecord> {
        val usedIds = mutableSetOf<String>()
        return tabs.map { tab ->
            val id = uniqueId(tab.id.ifBlank { "tab" }, usedIds)
            if (id == tab.id) tab else tab.copy(id = id)
        }
    }

    private fun normalizeRecentlyClosed(tabs: List<TabRecord>): List<TabRecord> {
        val seen = mutableSetOf<String>()
        return tabs
            .filter { !it.incognito && it.url.isNotBlank() && seen.add(it.url) }
            .take(10)
    }

    private fun isHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)

    private const val MAX_BOOKMARKS = 50_000
    private const val MAX_HISTORY_ENTRIES = 10_000
    private const val MAX_SHORTCUTS = 500
    private const val MAX_TABS = 500
    private const val MAX_NODES = 10_000
    private const val MAX_SUBSCRIPTIONS = 200
    private const val MAX_DOMAIN_LIST = 1_000

    // ---- 全量导入：合并 / 覆盖（纯函数，不落盘）----

    /**
     * 把导入数据应用到当前数据上，返回新数据（不修改入参、不落盘）。
     * UI 流程建议：parseFull -> preview 确认 -> 先把当前数据 exportFull
     * 存为 [backupFileName] 备份 -> applyImport -> 整体落盘 -> 刷新界面/重启内核。
     *
     * 两种策略共同点：
     * - 设置（含壁纸选择）一律用导入的覆盖；但 Linkding 两字段保留当前设备的，
     *   wallpaperAttemptDate 清空以便重新拉必应壁纸；
     * - 下载记录保留当前设备的（文件里没有）；
     * - systemEnabled 保留当前设备的（导入不自动开/关系统代理）；
     * - 相册壁纸图：文件里有就用文件的，没有就不动现有壁纸文件（结果为 null）。
     *
     * MERGE（合并）：
     * - 书签：当前顺序不变，导入里没有的按导入顺序追加；同 URL 跳过（保留当前标题）；
     * - 历史：按 URL 合并，同 URL 留较新的一条，按时间倒序，上限 HISTORY_CAP；
     * - 快捷方式：当前顺序不变，追加导入里 URL 不重复的（id 撞了自动改名）；
     *   当前为 null（未迁移）时以默认列表为基底；
     * - 标签/当前标签：保留当前的；最近关闭：当前优先合并去重，上限 10；
     * - 订阅：按链接（trim 后精确匹配）去重，重复的映射到现有订阅
     *   （现有名称为空时用导入的名称补上）；新订阅追加；
     * - 节点：依次按 rawLink、outboundJson、id 判重，重复的跳过并建立
     *   旧 id -> 现有 id 映射；id 撞了但内容不同则改名后加入；
     *   节点的 subscriptionId 按订阅映射改写，指向不存在订阅的改为手动节点；
     * - 选择与模式：保留当前的选中/国内/国外/路由/链式/订阅开关；
     *   当前没选而导入里选了的，按映射补上；当前完全没有节点和订阅
     *   （新装机合并≈恢复）时，路由/链式/订阅开关也用导入的；
     * - 流量：按映射后的节点 id 相加。
     *
     * OVERWRITE（覆盖）：
     * - 书签/历史/快捷方式/标签/最近关闭/节点/订阅/选择/模式/流量
     *   全部换成文件里的（文件内重复先去重，指向不存在节点的选中项清空）；
     * - 快捷方式为 null（文件里未迁移）时结果也为 null，界面按默认列表迁移。
     */
    fun applyImport(
        currentBrowser: BrowserState,
        currentNodes: NodeStore.State,
        imported: ExportBundle,
        strategy: MergeStrategy,
    ): MergeResult {
        // 防御：bundle 也可能由 UI/测试手工构造，进合并前先规范化一遍
        val impBrowser = imported.browser.copy(
            bookmarks = dedupeBookmarks(imported.browser.bookmarks),
            history = normalizeHistory(imported.browser.history),
            tabs = dedupeTabIds(imported.browser.tabs.filter { !it.incognito }),
            shortcuts = imported.browser.shortcuts?.let { dedupeShortcuts(it) },
            recentlyClosed = normalizeRecentlyClosed(imported.browser.recentlyClosed),
        )
        val impActive = impBrowser.tabs
            .firstOrNull { it.id == impBrowser.activeTabId }?.id
            ?: impBrowser.tabs.firstOrNull()?.id
        val impNodes = normalizeNodeState(imported.nodeState)

        val settings = impBrowser.settings.copy(
            linkdingUrl = currentBrowser.settings.linkdingUrl,
            linkdingTokenCipher = currentBrowser.settings.linkdingTokenCipher,
            wallpaperAttemptDate = "",
        )

        return when (strategy) {
            MergeStrategy.OVERWRITE -> {
                val browser = BrowserState(
                    bookmarks = impBrowser.bookmarks,
                    history = impBrowser.history,
                    settings = settings,
                    tabs = impBrowser.tabs,
                    activeTabId = impActive,
                    downloads = currentBrowser.downloads,
                    shortcuts = impBrowser.shortcuts,
                    recentlyClosed = impBrowser.recentlyClosed,
                )
                val nodes = impNodes.copy(
                    darkTheme = settings.darkTheme,
                    systemEnabled = currentNodes.systemEnabled,
                )
                MergeResult(
                    browser = browser,
                    nodeState = nodes,
                    customWallpaperBase64 = imported.customWallpaperBase64,
                    strategy = strategy,
                    stats = ImportStats(
                        bookmarksAdded = impBrowser.bookmarks.size,
                        bookmarksSkippedDuplicate =
                            imported.browser.bookmarks.size -
                                impBrowser.bookmarks.size,
                        historyAdded = impBrowser.history.size,
                        shortcutsAdded = impBrowser.shortcuts?.size ?: 0,
                        nodesAdded = impNodes.nodes.size,
                        nodesSkippedDuplicate = 0,
                        subscriptionsAdded = impNodes.subscriptions.size,
                        subscriptionsSkippedDuplicate =
                            imported.nodeState.subscriptions
                                .count { it.url.isNotBlank() } -
                                impNodes.subscriptions.size,
                    ),
                )
            }
            MergeStrategy.MERGE -> mergeImport(
                currentBrowser, currentNodes, imported,
                impBrowser, impNodes, settings,
            )
        }
    }

    private fun mergeImport(
        currentBrowser: BrowserState,
        currentNodes: NodeStore.State,
        imported: ExportBundle,
        impBrowser: BrowserState,
        impNodes: NodeStore.State,
        settings: BrowserSettings,
    ): MergeResult {
        // 书签
        val bookmarkMerge = mergeBookmarks(
            currentBrowser.bookmarks, impBrowser.bookmarks,
        )
        // 历史：并集后规范化（同 URL 留新、倒序、限量）
        val historyBefore = normalizeHistory(currentBrowser.history)
            .map { it.url }.toSet()
        val mergedHistory = normalizeHistory(
            currentBrowser.history + impBrowser.history,
        )
        val historyAdded = mergedHistory.count { it.url !in historyBefore }
        // 快捷方式
        val currentShortcuts = BrowserDataLogic
            .migrateShortcuts(currentBrowser.shortcuts)
        val shortcutUrls = currentShortcuts.map { it.url }.toMutableSet()
        val shortcutIds = currentShortcuts.map { it.id }.toMutableSet()
        val addedShortcuts = mutableListOf<HomeShortcut>()
        for (sc in impBrowser.shortcuts.orEmpty()) {
            if (!shortcutUrls.add(sc.url)) continue
            addedShortcuts += sc.copy(id = uniqueId(sc.id, shortcutIds))
        }
        // 最近关闭：当前优先
        val mergedClosed = normalizeRecentlyClosed(
            currentBrowser.recentlyClosed + impBrowser.recentlyClosed,
        )

        // 订阅：按链接去重，建立 导入订阅 id -> 最终订阅 id 映射
        val mergedSubs = currentNodes.subscriptions.toMutableList()
        val subByUrl = mergedSubs.associateBy { it.url.trim() }.toMutableMap()
        val usedSubIds = mergedSubs.map { it.id }.toMutableSet()
        val subIdMapping = mutableMapOf<String, String>()
        var subsAdded = 0
        var subsSkipped = 0
        for (sub in impNodes.subscriptions) {
            val existing = subByUrl[sub.url.trim()]
            if (existing != null) {
                subIdMapping[sub.id] = existing.id
                subsSkipped++
                // 现有订阅没名字时用导入的名字补上
                if (existing.name.isBlank() && sub.name.isNotBlank()) {
                    val idx = mergedSubs.indexOfFirst { it.id == existing.id }
                    val filled = existing.copy(name = sub.name)
                    mergedSubs[idx] = filled
                    subByUrl[sub.url.trim()] = filled
                }
            } else {
                val finalSub = sub.copy(id = uniqueId(sub.id, usedSubIds))
                mergedSubs += finalSub
                subByUrl[finalSub.url.trim()] = finalSub
                subIdMapping[sub.id] = finalSub.id
                subsAdded++
            }
        }

        // 节点：rawLink -> outboundJson -> id 判重，建立 导入节点 id -> 最终 id 映射
        val mergedNodes = currentNodes.nodes.toMutableList()
        val nodeByRawLink = mutableMapOf<String, NodeProfile>()
        val nodeByOutbound = mutableMapOf<String, NodeProfile>()
        val nodeById = mutableMapOf<String, NodeProfile>()
        fun indexNode(node: NodeProfile) {
            if (node.rawLink.isNotBlank()) {
                nodeByRawLink.putIfAbsent(node.rawLink, node)
            }
            if (node.outboundJson.isNotBlank()) {
                nodeByOutbound.putIfAbsent(node.outboundJson, node)
            }
            nodeById.putIfAbsent(node.id, node)
        }
        mergedNodes.forEach { indexNode(it) }
        val usedNodeIds = mergedNodes.map { it.id }.toMutableSet()
        val nodeIdMapping = mutableMapOf<String, String>()
        var nodesAdded = 0
        var nodesSkipped = 0
        for (node in impNodes.nodes) {
            val duplicate = node.rawLink.takeIf { it.isNotBlank() }
                ?.let { nodeByRawLink[it] }
                ?: node.outboundJson.takeIf { it.isNotBlank() }
                    ?.let { nodeByOutbound[it] }
                ?: nodeById[node.id]
            if (duplicate != null) {
                nodeIdMapping[node.id] = duplicate.id
                nodesSkipped++
                continue
            }
            val finalNode = node.copy(
                id = uniqueId(node.id, usedNodeIds),
                subscriptionId = node.subscriptionId?.let { subIdMapping[it] }
                    ?: node.subscriptionId?.takeIf { id ->
                        mergedSubs.any { it.id == id }
                    },
            )
            mergedNodes += finalNode
            indexNode(finalNode)
            nodeIdMapping[node.id] = finalNode.id
            nodesAdded++
        }
        val mergedNodeIds = mergedNodes.map { it.id }.toSet()

        // 流量：当前 + 导入（按映射），同节点相加
        val mergedTraffic = mutableMapOf<String, NodeStore.Traffic>()
        fun addTraffic(id: String, t: NodeStore.Traffic) {
            if (id !in mergedNodeIds) return
            val old = mergedTraffic[id] ?: NodeStore.Traffic()
            mergedTraffic[id] = NodeStore.Traffic(
                upload = saturatingAdd(old.upload, t.upload),
                download = saturatingAdd(old.download, t.download),
            )
        }
        currentNodes.traffic.forEach { (id, t) -> addTraffic(id, t) }
        impNodes.traffic.forEach { (id, t) ->
            nodeIdMapping[id]?.let { addTraffic(it, t) }
        }

        // 选择与模式：保留当前；当前没选的用导入的（按映射）补；
        // 当前无节点无订阅（新装机）时模式类开关也用导入的
        val freshInstall = currentNodes.nodes.isEmpty() &&
            currentNodes.subscriptions.isEmpty()
        fun pickSelection(current: String?, importedId: String?): String? =
            current?.takeIf { it in mergedNodeIds }
                ?: importedId?.let { nodeIdMapping[it] }
        val mergedNodeState = NodeStore.State(
            nodes = mergedNodes,
            selectedId = pickSelection(currentNodes.selectedId, impNodes.selectedId),
            routeMode = if (freshInstall) impNodes.routeMode
            else currentNodes.routeMode,
            darkTheme = settings.darkTheme,
            traffic = mergedTraffic,
            domesticId = pickSelection(currentNodes.domesticId, impNodes.domesticId),
            foreignId = pickSelection(currentNodes.foreignId, impNodes.foreignId),
            subscriptions = mergedSubs,
            systemSelectedId = pickSelection(
                currentNodes.systemSelectedId, impNodes.systemSelectedId,
            ),
            systemRouteMode = if (freshInstall) impNodes.systemRouteMode
            else currentNodes.systemRouteMode,
            systemDomesticId = pickSelection(
                currentNodes.systemDomesticId, impNodes.systemDomesticId,
            ),
            systemForeignId = pickSelection(
                currentNodes.systemForeignId, impNodes.systemForeignId,
            ),
            systemEnabled = currentNodes.systemEnabled,
            subscriptionEnabled = if (freshInstall) impNodes.subscriptionEnabled
            else currentNodes.subscriptionEnabled,
            browserChainEnabled = if (freshInstall) impNodes.browserChainEnabled
            else currentNodes.browserChainEnabled,
            systemChainEnabled = if (freshInstall) impNodes.systemChainEnabled
            else currentNodes.systemChainEnabled,
        )

        val browser = BrowserState(
            bookmarks = bookmarkMerge.bookmarks,
            history = mergedHistory,
            settings = settings,
            tabs = currentBrowser.tabs,
            activeTabId = currentBrowser.activeTabId,
            downloads = currentBrowser.downloads,
            shortcuts = currentShortcuts + addedShortcuts,
            recentlyClosed = mergedClosed,
        )
        return MergeResult(
            browser = browser,
            nodeState = mergedNodeState,
            customWallpaperBase64 = imported.customWallpaperBase64,
            strategy = MergeStrategy.MERGE,
            stats = ImportStats(
                bookmarksAdded = bookmarkMerge.added,
                bookmarksSkippedDuplicate = bookmarkMerge.skippedDuplicate,
                historyAdded = historyAdded,
                shortcutsAdded = addedShortcuts.size,
                nodesAdded = nodesAdded,
                nodesSkippedDuplicate = nodesSkipped,
                subscriptionsAdded = subsAdded,
                subscriptionsSkippedDuplicate = subsSkipped,
            ),
        )
    }

    private fun saturatingAdd(a: Long, b: Long): Long {
        val x = a.coerceAtLeast(0)
        val y = b.coerceAtLeast(0)
        return if (Long.MAX_VALUE - x < y) Long.MAX_VALUE else x + y
    }

    /**
     * 书签合并：当前顺序不变，导入里 URL 不重复的按导入顺序追加；
     * 同 URL（精确匹配）跳过并保留当前标题。HTML 导入也走这里。
     */
    fun mergeBookmarks(
        current: List<Bookmark>,
        imported: List<Bookmark>,
    ): BookmarkMergeResult {
        val seen = current.map { it.url }.toMutableSet()
        val added = mutableListOf<Bookmark>()
        var skipped = 0
        for (bookmark in imported) {
            if (bookmark.url.isBlank() || !seen.add(bookmark.url)) {
                skipped++
            } else {
                added += bookmark
            }
        }
        return BookmarkMergeResult(
            bookmarks = current + added,
            added = added.size,
            skippedDuplicate = skipped,
        )
    }

    // ---- 文件名（UI 用 SAF 时的建议名）----

    /** 全量导出文件名，如 zz-export-20261213-221836.json。 */
    @JvmOverloads
    fun exportFileName(
        at: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String = "zz-export-${timestamp(at, timeZone)}.json"

    /** 导入前自动备份当前数据的文件名，如 zz-backup-before-import-20261213-221836.json。 */
    @JvmOverloads
    fun backupFileName(
        at: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String = "zz-backup-before-import-${timestamp(at, timeZone)}.json"

    /** 书签 HTML 导出文件名，如 zz-bookmarks-20261213-221836.html。 */
    @JvmOverloads
    fun bookmarksHtmlFileName(
        at: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String = "zz-bookmarks-${timestamp(at, timeZone)}.html"

    private fun timestamp(at: Long, timeZone: TimeZone): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
            .apply { this.timeZone = timeZone }
            .format(Date(at))

    // ---- 书签 HTML（Netscape Bookmark 格式，Chrome/Edge/Firefox 可导入）----

    /**
     * 导出为 Netscape 书签 HTML（平铺一层，无文件夹——现有模型没有文件夹）。
     * 只导出 http/https 书签（javascript: 等危险 scheme 不写出）；
     * ADD_DATE 为创建时间秒数。标题与链接做 HTML 转义。
     */
    @JvmOverloads
    fun exportBookmarksHtml(
        bookmarks: List<Bookmark>,
        exportedAt: Long = System.currentTimeMillis(),
    ): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        sb.append("<!-- This is an automatically generated file.\n")
        sb.append("     It will be read and overwritten.\n")
        sb.append("     DO NOT EDIT! -->\n")
        sb.append("<META HTTP-EQUIV=\"Content-Type\" ")
        sb.append("CONTENT=\"text/html; charset=UTF-8\">\n")
        sb.append("<TITLE>Bookmarks</TITLE>\n")
        sb.append("<H1>Bookmarks</H1>\n")
        sb.append("<DL><p>\n")
        val seen = mutableSetOf<String>()
        for (bookmark in bookmarks) {
            val url = bookmark.url.trim()
            if (!isHttpUrl(url) || !seen.add(url)) continue
            val addDate = (if (bookmark.createdAt > 0) {
                bookmark.createdAt
            } else {
                exportedAt
            }) / 1000
            sb.append("    <DT><A HREF=\"").append(escapeHtmlAttr(url))
                .append("\" ADD_DATE=\"").append(addDate).append("\">")
                .append(escapeHtmlText(bookmark.title.ifBlank { url }))
                .append("</A>\n")
        }
        sb.append("</DL><p>\n")
        return sb.toString()
    }

    /**
     * 解析 Netscape 书签 HTML（容忍 Chrome/Edge/Firefox/Safari 的常见差异）：
     * - 标签与属性大小写不限，属性可单引号/双引号/无引号、顺序任意，
     *   ICON 等无关属性忽略；标题里的内嵌标签剥掉，实体（&amp; &#39;
     *   &#x1F600; &nbsp; 等）解码，空白折叠；
     * - 文件夹（H3 + DL 嵌套）拍平——现有模型没有文件夹；
     *   [folderPrefix] 为 true 时标题前加「文件夹/子文件夹 / 」前缀保留分组信息；
     * - 只收 http/https；place:、javascript:、chrome:、data: 等跳过并计数；
     * - 文件内同 URL 去重（保留第一条）并计数；
     * - ADD_DATE（秒）转 createdAt 毫秒，缺失/非法用 [defaultCreatedAt]，
     *   数值大得像毫秒（>10^12）时按毫秒处理；
     * - 标题为空用 URL 兜底。找不到任何书签时返回空列表（不抛异常），
     *   UI 据此提示「没找到可导入的书签」；文件过大抛 [ExportImportException]。
     * 解析结果再用 [mergeBookmarks] 与现有书签合并。
     */
    @JvmOverloads
    fun parseBookmarksHtml(
        html: String,
        defaultCreatedAt: Long = System.currentTimeMillis(),
        folderPrefix: Boolean = false,
    ): HtmlImportResult {
        if (html.length > MAX_IMPORT_CHARS) {
            fail(ImportError.TOO_LARGE, "文件太大，不像是书签文件。")
        }
        val bookmarks = mutableListOf<Bookmark>()
        val seen = mutableSetOf<String>()
        var skipped = 0
        var duplicates = 0
        // 文件夹栈：H3 给出待入文件夹名，紧随的 DL 把它压栈，</DL> 弹栈
        val folderStack = mutableListOf<String?>()
        var pendingFolder: String? = null

        for (match in HTML_TOKEN_REGEX.findAll(html)) {
            val token = match.value
            when {
                token.startsWith("</", ignoreCase = true) -> {
                    if (folderStack.isNotEmpty()) {
                        folderStack.removeAt(folderStack.lastIndex)
                    }
                    pendingFolder = null
                }
                token.startsWith("<DL", ignoreCase = true) -> {
                    folderStack += pendingFolder
                    pendingFolder = null
                }
                token.startsWith("<H3", ignoreCase = true) -> {
                    val name = cleanHtmlText(match.groupValues[1])
                    pendingFolder = name.takeIf { it.isNotBlank() }
                }
                else -> { // <A ...>标题</A>（组 2/3）或无闭合的 <A ...>标题（组 4/5）
                    val closed = match.groups[2] != null
                    val attrs = if (closed) {
                        match.groupValues[2]
                    } else {
                        match.groupValues[4]
                    }
                    val rawTitle = if (closed) {
                        match.groupValues[3]
                    } else {
                        match.groupValues[5]
                    }
                    val href = htmlAttr(attrs, "HREF")?.let { decodeEntities(it) }
                        ?.trim()
                    if (href.isNullOrBlank() || !isHttpUrl(href)) {
                        skipped++
                        continue
                    }
                    if (!seen.add(href)) {
                        duplicates++
                        continue
                    }
                    var title = cleanHtmlText(rawTitle).ifBlank { href }
                    if (folderPrefix) {
                        val path = folderStack.filterNotNull()
                            .filter { it.isNotBlank() }
                        if (path.isNotEmpty()) {
                            title = path.joinToString("/") + " / " + title
                        }
                    }
                    bookmarks += Bookmark(
                        title = title,
                        url = href,
                        createdAt = parseAddDate(attrs, defaultCreatedAt),
                    )
                    if (bookmarks.size > MAX_BOOKMARKS) {
                        fail(ImportError.CORRUPT, "书签数量异常，没有导入。")
                    }
                }
            }
        }
        return HtmlImportResult(
            bookmarks = bookmarks,
            skipped = skipped,
            duplicates = duplicates,
        )
    }

    /**
     * HTML 分词：文件夹标题 / DL 开 / DL 关 / 带闭合的 A / 无闭合的 A。
     * 属性段用 [^>]* 近似（属性值里含 > 的极端情况不处理，书签文件里不会有）。
     */
    private val HTML_TOKEN_REGEX = Regex(
        "(?is)<H3\\b[^>]*>(.*?)</H3\\s*>" +
            "|<DL\\b[^>]*>" +
            "|</DL\\s*>" +
            "|<A\\b([^>]*)>(.*?)</A\\s*>" +
            "|<A\\b([^>]*)>([^<\\r\\n]*)",
    )

    /** 从属性段里取某个属性值（双引号/单引号/无引号都认，大小写不限）。 */
    private fun htmlAttr(attrs: String, name: String): String? {
        val regex = Regex(
            "(?i)(?:^|\\s)" + Regex.escape(name) +
                "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))",
        )
        val match = regex.find(attrs) ?: return null
        return match.groupValues[1].ifEmpty {
            match.groupValues[2].ifEmpty { match.groupValues[3] }
        }
    }

    private fun parseAddDate(attrs: String, defaultCreatedAt: Long): Long {
        val raw = htmlAttr(attrs, "ADD_DATE")?.trim()?.toLongOrNull()
            ?: return defaultCreatedAt
        if (raw <= 0) return defaultCreatedAt
        // Netscape 规范是秒；个别工具写毫秒，大得离谱时按毫秒认
        return if (raw > 1_000_000_000_000L) raw else raw * 1000
    }

    /** 剥内嵌标签、解实体、折叠空白。 */
    private fun cleanHtmlText(raw: String): String =
        decodeEntities(raw.replace(Regex("(?s)<[^>]*>"), ""))
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun escapeHtmlText(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun escapeHtmlAttr(s: String): String = escapeHtmlText(s)
        .replace("\"", "&quot;")

    /**
     * HTML 实体解码：数字（十进制/十六进制）+ 常见命名实体；
     * 不认识的实体原样保留。&amp; 必须在同一趟里处理，
     * 避免 &amp;lt; 被二次解成 <（单趟正则天然满足）。
     */
    private fun decodeEntities(s: String): String {
        if (!s.contains('&')) return s
        return ENTITY_REGEX.replace(s) { match ->
            val body = match.groupValues[1]
            when {
                body.startsWith("#x", ignoreCase = true) ->
                    codePointToString(body.drop(2).toIntOrNull(16))
                        ?: match.value
                body.startsWith("#") ->
                    codePointToString(body.drop(1).toIntOrNull())
                        ?: match.value
                else -> NAMED_ENTITIES[body] ?: match.value
            }
        }
    }

    private fun codePointToString(codePoint: Int?): String? {
        if (codePoint == null || codePoint <= 0 || codePoint > 0x10FFFF) {
            return null
        }
        return runCatching {
            String(Character.toChars(codePoint))
        }.getOrNull()
    }

    private val ENTITY_REGEX = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);")

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"",
        "apos" to "'", "nbsp" to " ", "copy" to "©", "reg" to "®",
        "trade" to "™", "hellip" to "…", "mdash" to "—", "ndash" to "–",
        "laquo" to "«", "raquo" to "»", "middot" to "·", "bull" to "•",
        "deg" to "°", "plusmn" to "±", "times" to "×", "divide" to "÷",
        "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”",
        "sbquo" to "‚", "bdquo" to "„", "dagger" to "†", "permil" to "‰",
        "euro" to "€", "pound" to "£", "yen" to "¥", "cent" to "¢",
        "sect" to "§", "para" to "¶", "micro" to "µ", "iexcl" to "¡",
        "iquest" to "¿", "szlig" to "ß", "agrave" to "à", "aacute" to "á",
        "eacute" to "é", "egrave" to "è", "ccedil" to "ç", "ntilde" to "ñ",
        "ouml" to "ö", "uuml" to "ü", "auml" to "ä", "aring" to "å",
        "oslash" to "ø", "ae" to "æ", "oe" to "œ",
    )
}
