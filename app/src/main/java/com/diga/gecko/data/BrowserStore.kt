package com.diga.gecko.data

import com.diga.gecko.core.UserAgentPreset
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 浏览器状态持久化：一个 JSON 文件存书签/历史/设置/标签/下载。
 * 构造只吃 [File]（主界面传 File(context.filesDir, "browser.json")），
 * 不依赖 Android，方便 JVM 单元测试。
 *
 * 写法同 NodeStore：save 先写 .tmp 再 rename，避免写一半进程被杀导致数据损坏；
 * load 任何异常返回默认 [BrowserState]，字段全部 opt* 容错。
 * 标签存取直接复用 [BrowserDataLogic.serializeTabs] / [BrowserDataLogic.parseTabs]，
 * 保证无痕标签不落盘、activeTabId 回退规则两边一致。
 */
class BrowserStore(private val file: File) {

    @Synchronized
    fun load(): BrowserState {
        // v0.2.17：主文件损坏自动回退 .bak 恢复，不返回空数据被覆盖
        val text = SafeFiles.readWithBackup(file) ?: return BrowserState()
        return runCatching {
            val root = JSONObject(text)
            // 标签：把 root 里的 tabs/activeTabId 还原成 serializeTabs 的 JSON 再 parseTabs
            val tabsJson = JSONObject().apply {
                put("tabs", root.optJSONArray("tabs") ?: JSONArray())
                val active = root.optString("activeTabId")
                put("activeTabId", active.ifBlank { JSONObject.NULL })
            }.toString()
            val (tabs, activeTabId) = BrowserDataLogic.parseTabs(tabsJson)
            BrowserState(
                bookmarks = parseBookmarks(root.optJSONArray("bookmarks")),
                history = parseHistory(root.optJSONArray("history")),
                settings = parseSettings(root.optJSONObject("settings")),
                tabs = tabs,
                activeTabId = activeTabId,
                downloads = parseDownloads(root.optJSONArray("downloads")),
                // shortcuts 字段不存在 = 老版本数据，保持 null 由逻辑层迁移默认列表；
                // 字段存在（含空数组）= 用户已编辑过，原样用
                shortcuts = if (root.has("shortcuts")) {
                    parseShortcuts(root.optJSONArray("shortcuts"))
                } else {
                    null
                },
                recentlyClosed = parseRecentlyClosed(root.optJSONArray("recentlyClosed")),
            )
        }.getOrDefault(BrowserState())
    }

    @Synchronized
    fun save(state: BrowserState) {
        // 标签走 serializeTabs：过滤无痕 + activeTabId 回退，再把结果嵌入 root
        val tabsObj = JSONObject(
            BrowserDataLogic.serializeTabs(state.tabs, state.activeTabId),
        )
        val root = JSONObject().apply {
            put(
                "bookmarks",
                JSONArray().apply {
                    state.bookmarks.forEach { b ->
                        put(
                            JSONObject().apply {
                                put("title", b.title)
                                put("url", b.url)
                                put("createdAt", b.createdAt)
                            },
                        )
                    }
                },
            )
            put(
                "history",
                JSONArray().apply {
                    state.history.take(HISTORY_CAP).forEach { h ->
                        put(
                            JSONObject().apply {
                                put("title", h.title)
                                put("url", h.url)
                                put("visitedAt", h.visitedAt)
                            },
                        )
                    }
                },
            )
            put(
                "settings",
                JSONObject().apply {
                    put("searchEngine", state.settings.searchEngine.name)
                    put("darkTheme", state.settings.darkTheme)
                    put("userAgentPreset", state.settings.userAgentPreset)
                    put("textZoom", state.settings.textZoom)
                    put("adBlockEnabled", state.settings.adBlockEnabled)
                    put("adBlockCount", state.settings.adBlockCount)
                    put("adAllowlist", JSONArray(state.settings.adAllowlist))
                    put("subscriptionAutoUpdateHours",
                        state.settings.subscriptionAutoUpdateHours)
                    put("linkdingUrl", state.settings.linkdingUrl)
                    put("linkdingTokenCipher", state.settings.linkdingTokenCipher)
                    put("autoTranslateDomains",
                        JSONArray(state.settings.autoTranslateDomains))
                    put("translateFabHiddenDomains",
                        JSONArray(state.settings.translateFabHiddenDomains))
                    put("translateFabRight", state.settings.translateFabRight)
                    put("translateFabXFraction",
                        state.settings.translateFabXFraction.toDouble())
                    put("translateFabYFraction",
                        state.settings.translateFabYFraction.toDouble())
                    put("vpnFabRight", state.settings.vpnFabRight)
                    put("vpnFabXFraction",
                        state.settings.vpnFabXFraction.toDouble())
                    put("vpnFabYFraction",
                        state.settings.vpnFabYFraction.toDouble())
                    put("localNodesExpanded", state.settings.localNodesExpanded)
                    put("siteTextZoom", JSONObject().apply {
                        state.settings.siteTextZoom.forEach { (host, percent) ->
                            put(host, percent)
                        }
                    })
                    put("pullRefreshEnabled",
                        state.settings.pullRefreshEnabled)
                    put("wallpaperEnabled",
                        state.settings.wallpaperEnabled)
                    put("wallpaperMode", state.settings.wallpaperMode)
                    put("wallpaperAttemptDate",
                        state.settings.wallpaperAttemptDate)
                    put("wallpaperDate", state.settings.wallpaperDate)
                    put("wallpaperManualIdx",
                        state.settings.wallpaperManualIdx)
                },
            )
            put("tabs", tabsObj.optJSONArray("tabs") ?: JSONArray())
            put("activeTabId", tabsObj.opt("activeTabId") ?: JSONObject.NULL)
            put(
                "downloads",
                JSONArray().apply {
                    state.downloads.take(DOWNLOADS_CAP).forEach { d ->
                        put(
                            JSONObject().apply {
                                put("id", d.id)
                                put("fileName", d.fileName)
                                put("url", d.url)
                                put("totalBytes", d.totalBytes)
                                put("downloadedBytes", d.downloadedBytes)
                                put("status", d.status)
                                put("createdAt", d.createdAt)
                                put("localUri", d.localUri ?: JSONObject.NULL)
                                put("mimeType", d.mimeType ?: JSONObject.NULL)
                                put("error", d.error ?: JSONObject.NULL)
                                put("etag", d.etag ?: JSONObject.NULL)
                                put(
                                    "lastModified",
                                    d.lastModified ?: JSONObject.NULL,
                                )
                                put("kind", d.kind)
                                put("btRoute", d.btRoute)
                                put("infoHash", d.infoHash ?: JSONObject.NULL)
                                put("saveDir", d.saveDir ?: JSONObject.NULL)
                            },
                        )
                    }
                },
            )
            // shortcuts 为 null 时不写字段（保持老数据语义）；迁移后由 ViewModel 落盘
            state.shortcuts?.let { shortcuts ->
                put(
                    "shortcuts",
                    JSONArray().apply {
                        shortcuts.forEach { sc ->
                            put(
                                JSONObject().apply {
                                    put("id", sc.id)
                                    put("title", sc.title)
                                    put("url", sc.url)
                                },
                            )
                        }
                    },
                )
            }
            put(
                "recentlyClosed",
                JSONArray().apply {
                    state.recentlyClosed.take(10).forEach { tab ->
                        put(
                            JSONObject().apply {
                                put("id", tab.id)
                                put("url", tab.url)
                                put("title", tab.title)
                            },
                        )
                    }
                },
            )
        }
        // v0.2.17：原子写 + fsync + 上一份备份（SafeFiles）
        SafeFiles.writeAtomic(file, root.toString())
    }

    private fun parseBookmarks(arr: JSONArray?): List<Bookmark> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (url.isBlank()) continue
                add(
                    Bookmark(
                        title = obj.optString("title").ifBlank { url },
                        url = url,
                        createdAt = obj.optLong("createdAt"),
                    ),
                )
            }
        }
    }

    private fun parseHistory(arr: JSONArray?): List<HistoryEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (url.isBlank()) continue
                add(
                    HistoryEntry(
                        title = obj.optString("title"),
                        url = url,
                        visitedAt = obj.optLong("visitedAt"),
                    ),
                )
                if (size >= HISTORY_CAP) break
            }
        }
    }

    private fun parseSettings(obj: JSONObject?): BrowserSettings {
        if (obj == null) return BrowserSettings()
        return BrowserSettings(
            searchEngine = runCatching {
                SearchEngine.valueOf(obj.optString("searchEngine"))
            }.getOrDefault(SearchEngine.GOOGLE),
            darkTheme = obj.optBoolean("darkTheme", false),
            // v0.4.6 浏览器标识：旧 desktopMode 开迁移为 Windows、关为安卓
            userAgentPreset = UserAgentPreset.migrate(
                obj.optString("userAgentPreset").takeIf { it.isNotBlank() },
                obj.optBoolean("desktopMode", false),
            ).name,
            textZoom = obj.optInt("textZoom", 100).coerceIn(50, 200),
            adBlockEnabled = obj.optBoolean("adBlockEnabled", true),
            adBlockCount = obj.optLong("adBlockCount", 0),
            adAllowlist = obj.optJSONArray("adAllowlist")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
                    }
                }
            } ?: emptyList(),
            subscriptionAutoUpdateHours = obj.optInt("subscriptionAutoUpdateHours", 0),
            // v0.3.2 已移除该功能：旧配置加载时清掉，不再保留
            linkdingUrl = "",
            linkdingTokenCipher = "",
            // v0.3.6 已移除自定义翻译接口：旧配置不再读取，下次保存即从文件中清除
            autoTranslateDomains = parseStringList(
                obj.optJSONArray("autoTranslateDomains"),
            ),
            translateFabHiddenDomains = parseStringList(
                obj.optJSONArray("translateFabHiddenDomains"),
            ),
            translateFabRight = obj.optBoolean("translateFabRight", true),
            translateFabXFraction = obj.optDouble("translateFabXFraction", -1.0)
                .toFloat().let {
                    if (it.isNaN() || it < 0f) -1f else it.coerceAtMost(1f)
                },
            translateFabYFraction = obj.optDouble("translateFabYFraction", 0.75)
                .toFloat().let {
                    if (it.isNaN()) 0.75f else it.coerceIn(0f, 1f)
                },
            vpnFabRight = obj.optBoolean("vpnFabRight", true),
            vpnFabXFraction = obj.optDouble("vpnFabXFraction", -1.0)
                .toFloat().let {
                    if (it.isNaN() || it < 0f) -1f else it.coerceAtMost(1f)
                },
            vpnFabYFraction = obj.optDouble("vpnFabYFraction", 0.62)
                .toFloat().let {
                    if (it.isNaN()) 0.62f else it.coerceIn(0f, 1f)
                },
            // 老数据无此字段：默认展开，和 v0.2.3 本地节点平铺一致
            localNodesExpanded = obj.optBoolean("localNodesExpanded", true),
            siteTextZoom = parseSiteTextZoom(obj.optJSONObject("siteTextZoom")),
            // 老数据无此字段：默认开，保持 v0.2.6-v0.2.9 行为
            pullRefreshEnabled = obj.optBoolean("pullRefreshEnabled", true),
            // v0.2.14 壁纸：老数据默认开必应每日一图
            wallpaperEnabled = obj.optBoolean("wallpaperEnabled", true),
            wallpaperMode = obj.optString("wallpaperMode")
                .takeIf { it == "CUSTOM" } ?: "BING",
            wallpaperAttemptDate = obj.optString("wallpaperAttemptDate"),
            wallpaperDate = obj.optString("wallpaperDate"),
            wallpaperManualIdx = obj.optInt("wallpaperManualIdx", 0)
                .coerceIn(0, 7),
        )
    }

    private fun parseSiteTextZoom(obj: JSONObject?): Map<String, Int> {
        if (obj == null) return emptyMap()
        return buildMap {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val host = keys.next().trim().lowercase()
                if (host.isBlank()) continue
                val percent = obj.optInt(host, 0)
                if (percent in 50..200) put(host, percent)
            }
        }
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }.distinct()
    }

    private fun parseDownloads(arr: JSONArray?): List<DownloadRecord> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val url = obj.optString("url")
                if (id.isBlank() || url.isBlank()) continue
                val status = obj.optString("status")
                add(
                    DownloadRecord(
                        id = id,
                        fileName = obj.optString("fileName"),
                        url = url,
                        totalBytes = obj.optLong("totalBytes", -1),
                        downloadedBytes = obj.optLong("downloadedBytes", 0),
                        // 未知状态按 FAILED 处理，避免界面上永远转圈
                        status = status.takeIf { it in VALID_STATUSES }
                            ?: DownloadRecord.STATUS_FAILED,
                        createdAt = obj.optLong("createdAt"),
                        localUri = obj.optString("localUri").takeIf { it.isNotBlank() },
                        mimeType = obj.optString("mimeType").takeIf { it.isNotBlank() },
                        error = obj.optString("error").takeIf { it.isNotBlank() },
                        etag = obj.optString("etag").takeIf { it.isNotBlank() },
                        lastModified = obj.optString("lastModified")
                            .takeIf { it.isNotBlank() },
                        kind = obj.optString("kind")
                            .takeIf { it == "BT" } ?: "HTTP",
                        btRoute = obj.optString("btRoute")
                            .takeIf { it == "DIRECT" } ?: "NODE",
                        infoHash = obj.optString("infoHash")
                            .takeIf { it.isNotBlank() },
                        saveDir = obj.optString("saveDir")
                            .takeIf { it.isNotBlank() },
                    ),
                )
                if (size >= DOWNLOADS_CAP) break
            }
        }
    }

    private fun parseShortcuts(arr: JSONArray?): List<HomeShortcut> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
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

    private fun parseRecentlyClosed(arr: JSONArray?): List<TabRecord> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (url.isBlank()) continue
                add(
                    TabRecord(
                        id = obj.optString("id").ifBlank { "closed-$i" },
                        url = url,
                        title = obj.optString("title"),
                        incognito = false,
                    ),
                )
                if (size >= 10) break
            }
        }
    }

    companion object {
        const val HISTORY_CAP = BrowserDataLogic.HISTORY_CAP
        const val DOWNLOADS_CAP = 100
        private val VALID_STATUSES = setOf(
            DownloadRecord.STATUS_RUNNING,
            DownloadRecord.STATUS_DONE,
            DownloadRecord.STATUS_FAILED,
            DownloadRecord.STATUS_PAUSED,
            DownloadRecord.STATUS_SEEDING,
        )
    }
}
