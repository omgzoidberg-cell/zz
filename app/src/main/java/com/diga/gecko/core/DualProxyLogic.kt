package com.diga.gecko.core

import com.diga.gecko.data.RouteMode

/**
 * v0.4.0 双开关纯逻辑：浏览器代理 / 系统代理两套开关，各选各的节点与路由模式。
 * 只依赖 java.* 与数据枚举，方便 JVM 单元测试。
 */

/** 代理侧：浏览器（mixed 入站，只代理 z 自己）/ 系统（TUN 入站，代理全手机）。 */
enum class ProxySide(val label: String, val inboundTag: String) {
    BROWSER("浏览器", "browser-in"),
    SYSTEM("系统", "tun-in"),
}

/** 一侧的选择：节点 + 路由模式 + 自动模式国内/国外节点 + 链式开关。 */
data class SideSelection(
    val selectedId: String? = null,
    val routeMode: RouteMode = RouteMode.SPLIT,
    val domesticId: String? = null,
    val foreignId: String? = null,
    /** v0.2.11 链式代理（国内前置→国外落地），每侧独立，默认关。 */
    val chainEnabled: Boolean = false,
)

/** 内核开关组合：任一侧开内核运行，都关停内核。 */
enum class CoreCombo { NONE, BROWSER_ONLY, SYSTEM_ONLY, BOTH }

enum class VpnFabState { HIDDEN, CONNECTING, CONNECTED }

object DualProxyLogic {

    /**
     * v0.4.1 浏览器接管逻辑：浏览器网页/App 自发请求实际走哪一侧选择。
     * 浏览器开关开 -> 浏览器侧（双开优先浏览器侧）；只开系统 -> 系统侧接管
     * 浏览器；双关 -> null（直连）。浏览器流量始终走内部 mixed 入口，
     * 只是按此结果决定入口路由到哪一侧节点/模式，不动 TUN 防回环。
     */
    fun effectiveBrowserSide(
        browserEnabled: Boolean,
        systemEnabled: Boolean,
    ): ProxySide? = when {
        browserEnabled -> ProxySide.BROWSER
        systemEnabled -> ProxySide.SYSTEM
        else -> null
    }

    /** 浏览器流量是否被代理（任一开关开即被代理，含系统接管）。 */
    fun browserProxied(browserEnabled: Boolean, systemEnabled: Boolean): Boolean =
        effectiveBrowserSide(browserEnabled, systemEnabled) != null

    fun combo(browserEnabled: Boolean, systemEnabled: Boolean): CoreCombo = when {
        browserEnabled && systemEnabled -> CoreCombo.BOTH
        browserEnabled -> CoreCombo.BROWSER_ONLY
        systemEnabled -> CoreCombo.SYSTEM_ONLY
        else -> CoreCombo.NONE
    }

    /**
     * 旧数据迁移：v0.3.7 以前只有一套选择（浏览器侧）。
     * 系统侧字段缺失（null 表示旧文件没有该键）时默认同浏览器侧当前选择；
     * 系统侧已有值（含空字符串表示用户明确未选）则保留，不覆盖。
     */
    fun migrateSystemSelection(
        browser: SideSelection,
        systemSelectedId: String?,
        systemRouteMode: RouteMode?,
        systemDomesticId: String?,
        systemForeignId: String?,
        hasSystemKeys: Boolean,
    ): SideSelection = if (!hasSystemKeys) {
        browser
    } else {
        SideSelection(
            selectedId = systemSelectedId?.takeIf { it.isNotBlank() },
            routeMode = systemRouteMode ?: RouteMode.SPLIT,
            domesticId = systemDomesticId?.takeIf { it.isNotBlank() },
            foreignId = systemForeignId?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * 删除节点后一侧选择的回落：选中被删 -> 剩余第一个；
     * 国内/国外被删 -> 置空（自动模式缺节点时配置层退回分流）。
     * 两侧各自调用，互不影响。
     */
    fun afterNodeDeleted(
        selection: SideSelection,
        deletedId: String,
        remainingIds: List<String>,
    ): SideSelection = selection.copy(
        selectedId = if (selection.selectedId == deletedId) {
            remainingIds.firstOrNull()
        } else {
            selection.selectedId
        },
        domesticId = if (selection.domesticId == deletedId) null else selection.domesticId,
        foreignId = if (selection.foreignId == deletedId) null else selection.foreignId,
    )

    /** 节点是否被任一侧使用（编辑/删除后判断是否需重启内核）。 */
    fun nodeInUse(
        browser: SideSelection,
        system: SideSelection,
        nodeId: String,
    ): Boolean = listOf(browser, system).any {
        it.selectedId == nodeId || it.domesticId == nodeId || it.foreignId == nodeId
    }

    private fun sideState(enabled: Boolean, status: ConnectionStatus): String = when {
        !enabled -> "已关闭"
        status == ConnectionStatus.STARTED -> "已开启"
        status == ConnectionStatus.STARTING -> "连接中"
        status == ConnectionStatus.STOPPING -> "关闭中"
        else -> "启动失败"
    }

    /**
     * 主页代理图标行文案（双开关）：两边都关显示浏览器节点 + 已关闭（同旧版）；
     * 任一开显示开着的那边（双开显示「浏览器节点 / 系统节点 · 已开启」）。
     */
    fun homeStatusText(
        browserEnabled: Boolean,
        browserStatus: ConnectionStatus,
        browserNodeName: String?,
        systemEnabled: Boolean,
        systemStatus: ConnectionStatus,
        systemNodeName: String?,
    ): String {
        if (!browserEnabled && !systemEnabled) {
            val name = browserNodeName?.trim().orEmpty()
            return if (name.isEmpty()) "已关闭" else "$name · 已关闭"
        }
        if (browserEnabled && systemEnabled) {
            val names = listOfNotNull(
                browserNodeName?.trim()?.takeIf { it.isNotEmpty() },
                systemNodeName?.trim()?.takeIf { it.isNotEmpty() },
            ).joinToString(" / ")
            val state = when {
                browserStatus == ConnectionStatus.STARTED &&
                    systemStatus == ConnectionStatus.STARTED -> "已开启"
                browserStatus == ConnectionStatus.STARTING ||
                    systemStatus == ConnectionStatus.STARTING -> "连接中"
                else -> "启动失败"
            }
            return if (names.isEmpty()) state else "$names · $state"
        }
        return if (browserEnabled) {
            val name = browserNodeName?.trim().orEmpty()
            val state = sideState(true, browserStatus)
            if (name.isEmpty()) state else "$name · $state"
        } else {
            val name = systemNodeName?.trim().orEmpty()
            val state = sideState(true, systemStatus)
            if (name.isEmpty()) "系统 · $state" else "系统 $name · $state"
        }
    }

    /** 主页代理行是否显示开启色：任一侧已连接。 */
    fun homeProxyOn(
        browserEnabled: Boolean,
        browserStatus: ConnectionStatus,
        systemEnabled: Boolean,
        systemStatus: ConnectionStatus,
    ): Boolean =
        (browserEnabled && browserStatus == ConnectionStatus.STARTED) ||
            (systemEnabled && systemStatus == ConnectionStatus.STARTED)

    /**
     * VPN 悬浮图标状态（双开关）：任一侧开就显示；
     * 任一侧连接中转圈，两边都失败/关闭隐藏。
     */
    fun fabState(
        browserEnabled: Boolean,
        browserStatus: ConnectionStatus,
        systemEnabled: Boolean,
        systemStatus: ConnectionStatus,
    ): VpnFabState {
        val sides = listOf(
            browserEnabled to browserStatus,
            systemEnabled to systemStatus,
        ).filter { it.first }
        if (sides.isEmpty()) return VpnFabState.HIDDEN
        if (sides.any { it.second == ConnectionStatus.STARTED }) {
            return VpnFabState.CONNECTED
        }
        if (sides.any {
                it.second == ConnectionStatus.STARTING ||
                    it.second == ConnectionStatus.STOPPING
            }
        ) {
            return VpnFabState.CONNECTING
        }
        return VpnFabState.HIDDEN
    }

    /**
     * 悬浮图标长按断哪边：浏览器侧开着先断浏览器侧；
     * 只开系统侧时断系统侧；都关返回 null。
     */
    fun fabLongPressSide(
        browserEnabled: Boolean,
        systemEnabled: Boolean,
    ): ProxySide? = when {
        browserEnabled -> ProxySide.BROWSER
        systemEnabled -> ProxySide.SYSTEM
        else -> null
    }
}
