package com.diga.gecko.data

import android.content.Context
import com.diga.gecko.core.DualProxyLogic
import com.diga.gecko.core.SideSelection
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 节点持久化：一个 JSON 文件存全部节点 + 两侧选择。
 * v0.4.0 双开关：浏览器侧沿用旧键（selectedId/routeMode/domesticId/foreignId），
 * 系统侧用 system* 新键；旧文件无 system* 键时系统侧默认同浏览器侧（迁移）。
 * systemEnabled 持久化：进程被杀后系统 VPN 服务重启可恢复系统代理；
 * 浏览器开关不持久化（同旧版，重启 App 默认关，fail-closed 不直连的前提是用户手动开）。
 */
/** 路由模式：分流（国内直连）或全局（全部走节点）。 */
enum class RouteMode(val label: String) {
    SPLIT("分流"),
    GLOBAL("全局"),
    AUTO("自动"),
}

class NodeStore(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, "nodes.json"))

    /** 一条订阅：更新时按 subscriptionId 替换其名下节点，手动节点不受影响。 */
    data class Subscription(
        val id: String,
        val url: String,
        val name: String = "",
        val updatedAt: Long = 0,
    )

    /** 单个节点的累计流量（字节）。 */
    data class Traffic(val upload: Long = 0, val download: Long = 0)

    data class State(
        val nodes: List<NodeProfile> = emptyList(),
        // 浏览器侧选择（旧键）
        val selectedId: String? = null,
        val routeMode: RouteMode = RouteMode.SPLIT,
        val darkTheme: Boolean = false,
        val traffic: Map<String, Traffic> = emptyMap(),
        /** 浏览器侧自动模式：国内流量走的节点 / 国外流量走的节点。 */
        val domesticId: String? = null,
        val foreignId: String? = null,
        val subscriptions: List<Subscription> = emptyList(),
        // 系统侧选择（v0.4.0 双开关，各选各的）
        val systemSelectedId: String? = null,
        val systemRouteMode: RouteMode = RouteMode.SPLIT,
        val systemDomesticId: String? = null,
        val systemForeignId: String? = null,
        /** 系统代理开关意图（持久化，VPN 服务进程重启后恢复）。 */
        val systemEnabled: Boolean = false,
        /** 订阅开关（主页）：关时订阅节点保留可选，只停自动更新。 */
        val subscriptionEnabled: Boolean = true,
        /** v0.2.11 链式代理每侧独立开关，默认关，老数据无字段按关。 */
        val browserChainEnabled: Boolean = false,
        val systemChainEnabled: Boolean = false,
    ) {
        val browserSelection: SideSelection
            get() = SideSelection(
                selectedId, routeMode, domesticId, foreignId, browserChainEnabled,
            )
        val systemSelection: SideSelection
            get() = SideSelection(
                systemSelectedId, systemRouteMode, systemDomesticId,
                systemForeignId, systemChainEnabled,
            )
    }

    @Synchronized
    fun load(): State {
        // v0.2.17：主文件损坏自动回退 .bak 恢复节点/订阅，不全丢
        val text = SafeFiles.readWithBackup(file) ?: return State()
        return runCatching { fromJson(JSONObject(text)) }
            .getOrDefault(State())
    }

    @Synchronized
    fun save(state: State) {
        // v0.2.17：原子写 + fsync + 上一份备份（SafeFiles）
        SafeFiles.writeAtomic(file, toJson(state).toString())
    }

    companion object {
        fun toJson(state: State): JSONObject = JSONObject().apply {
            put("nodes", JSONArray().apply { state.nodes.forEach { put(it.toJson()) } })
            put("selectedId", state.selectedId ?: "")
            put("routeMode", state.routeMode.name)
            put("darkTheme", state.darkTheme)
            put("domesticId", state.domesticId ?: "")
            put("foreignId", state.foreignId ?: "")
            put("systemSelectedId", state.systemSelectedId ?: "")
            put("systemRouteMode", state.systemRouteMode.name)
            put("systemDomesticId", state.systemDomesticId ?: "")
            put("systemForeignId", state.systemForeignId ?: "")
            put("systemEnabled", state.systemEnabled)
            put("subscriptionEnabled", state.subscriptionEnabled)
            put("browserChainEnabled", state.browserChainEnabled)
            put("systemChainEnabled", state.systemChainEnabled)
            put("subscriptions", JSONArray().apply {
                state.subscriptions.forEach { sub ->
                    put(JSONObject().apply {
                        put("id", sub.id)
                        put("url", sub.url)
                        put("name", sub.name)
                        put("updatedAt", sub.updatedAt)
                    })
                }
            })
            put("traffic", JSONObject().apply {
                state.traffic.forEach { (id, t) ->
                    put(id, JSONObject().apply {
                        put("upload", t.upload)
                        put("download", t.download)
                    })
                }
            })
        }

        fun fromJson(root: JSONObject): State {
            val arr = root.optJSONArray("nodes") ?: JSONArray()
            val nodes = buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(NodeProfile.fromJson(it)) }
                }
            }
            val browser = SideSelection(
                selectedId = root.optString("selectedId").takeIf { it.isNotBlank() },
                routeMode = runCatching { RouteMode.valueOf(root.optString("routeMode")) }
                    .getOrDefault(RouteMode.SPLIT),
                domesticId = root.optString("domesticId").takeIf { it.isNotBlank() },
                foreignId = root.optString("foreignId").takeIf { it.isNotBlank() },
            )
            // 迁移：旧文件没有 system* 键 -> 系统侧默认同浏览器侧当前选择
            val system = DualProxyLogic.migrateSystemSelection(
                browser = browser,
                systemSelectedId = root.optString("systemSelectedId"),
                systemRouteMode = runCatching {
                    RouteMode.valueOf(root.optString("systemRouteMode"))
                }.getOrNull(),
                systemDomesticId = root.optString("systemDomesticId"),
                systemForeignId = root.optString("systemForeignId"),
                hasSystemKeys = root.has("systemSelectedId") ||
                    root.has("systemRouteMode"),
            )
            return State(
                nodes = nodes,
                selectedId = browser.selectedId,
                routeMode = browser.routeMode,
                darkTheme = root.optBoolean("darkTheme", false),
                traffic = parseTraffic(root.optJSONObject("traffic")),
                domesticId = browser.domesticId,
                foreignId = browser.foreignId,
                subscriptions = parseSubscriptions(root.optJSONArray("subscriptions")),
                systemSelectedId = system.selectedId,
                systemRouteMode = system.routeMode,
                systemDomesticId = system.domesticId,
                systemForeignId = system.foreignId,
                systemEnabled = root.optBoolean("systemEnabled", false),
                subscriptionEnabled = root.optBoolean("subscriptionEnabled", true),
                browserChainEnabled = root.optBoolean("browserChainEnabled", false),
                systemChainEnabled = root.optBoolean("systemChainEnabled", false),
            )
        }

        private fun parseSubscriptions(arr: JSONArray?): List<Subscription> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url")
                    if (url.isBlank()) continue
                    add(
                        Subscription(
                            id = obj.optString("id")
                                .ifBlank { java.util.UUID.randomUUID().toString() },
                            url = url,
                            name = obj.optString("name"),
                            updatedAt = obj.optLong("updatedAt"),
                        ),
                    )
                }
            }
        }

        private fun parseTraffic(obj: JSONObject?): Map<String, Traffic> {
            if (obj == null) return emptyMap()
            return buildMap {
                obj.keys().forEach { id ->
                    val t = obj.optJSONObject(id) ?: return@forEach
                    put(id, Traffic(t.optLong("upload"), t.optLong("download")))
                }
            }
        }
    }
}
