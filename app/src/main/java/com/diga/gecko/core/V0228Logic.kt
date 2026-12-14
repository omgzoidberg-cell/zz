package com.diga.gecko.core

import com.diga.gecko.data.RouteMode

/**
 * v0.2.28 纯逻辑：浏览器代理与系统代理真正独立——两边可同时
 * 开也可单独开，各自独立选国内节点、国外节点、模式
 * （分流/全局/自动）与链式开关；节点池共用一份，选中状态
 * 按侧分别标记。去掉 v0.2.27 标题旁双开小开关与单范围三段
 * 选，代理页改「浏览器 / 系统」两段切换当前编辑侧，下方
 * 模式/国内/国外/链式/订阅/本地节点都作用于当前侧；每侧
 * 各有自己的醒目开关行。所有开关统一实心蓝色（关闭实心灰
 * 不变），深浅模式不透明清晰。
 * 只依赖 java.* 与同包枚举，方便 JVM 单元测试。
 */
object V0228Logic {

    /** v0.2.28 独立双侧迁移完成标记 key（SharedPreferences "gecko"）。 */
    const val PREF_INDEPENDENT_V228 = "proxyIndependentV228"

    // ------------------------------------------------ 蓝色开关

    /**
     * 全 App 开关开启实心蓝（代理/链式/设置/订阅/主页入口
     * 图标/连接悬浮键共用，与强调色/延迟数字同色系）。
     * alpha 恒 FF，深浅模式都与白钮/背景对比清楚。
     */
    fun blueSwitchOnColor(dark: Boolean): Int =
        if (dark) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()

    // ------------------------------------------------ 老数据迁移

    /** 迁移结果：两侧开关 + 两侧选择（互不镜像）。 */
    data class Migrated(
        val browserEnabled: Boolean,
        val systemEnabled: Boolean,
        val browserSelection: SideSelection,
        val systemSelection: SideSelection,
    )

    /**
     * 老数据迁移到独立双侧，不丢选择：
     * - 已迁移过（[alreadyIndependent]）：开关与选择原样，
     *   绝不再镜像（改一侧不串另一侧）。
     * - v0.2.20~v0.2.27 镜像时代（有单范围持久化）：共用
     *   选择复制到两侧（取当时生效侧那份：全局系统取系统
     *   侧，其余取浏览器侧；镜像正常时两侧本就一致）；
     *   开关以旧双标志为准（双开=两标志都开；系统被顶掉
     *   只清了系统标志时回落仅浏览器，不复活系统侧）。
     * - 更老双开关时代（无单范围）：两侧本就各选各的，
     *   开关与选择原样保留（系统侧缺字段时 NodeStore 已
     *   按浏览器侧补齐）。
     */
    fun migrate(
        persistedScope: ProxyScope?,
        browserFlag: Boolean,
        systemFlag: Boolean,
        browserSelection: SideSelection,
        systemSelection: SideSelection,
        alreadyIndependent: Boolean,
    ): Migrated {
        if (alreadyIndependent || persistedScope == null) {
            return Migrated(
                browserFlag, systemFlag, browserSelection, systemSelection,
            )
        }
        val unified = if (persistedScope == ProxyScope.SYSTEM) {
            systemSelection
        } else {
            browserSelection
        }
        return Migrated(browserFlag, systemFlag, unified, unified)
    }

    // ------------------------------------------------ 状态文案

    /** 任一侧开着（主页入口/悬浮键判定）。 */
    fun anyOn(browserEnabled: Boolean, systemEnabled: Boolean): Boolean =
        browserEnabled || systemEnabled

    /**
     * 状态卡标题（总览）：两边都开显示两边节点，只开一边
     * 显示那边节点，都关显示浏览器侧当前节点（下次打开的
     * 参考）；无节点显示「还没有节点」。
     */
    fun statusCardTitle(
        browserEnabled: Boolean,
        browserNodeName: String?,
        systemEnabled: Boolean,
        systemNodeName: String?,
    ): String {
        val browser = browserNodeName?.trim()?.takeIf { it.isNotEmpty() }
        val system = systemNodeName?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            browserEnabled && systemEnabled -> when {
                browser != null && system != null ->
                    if (browser == system) browser
                    else "浏览器 $browser / 系统 $system"
                else -> browser ?: system ?: "还没有节点"
            }
            systemEnabled -> system ?: browser ?: "还没有节点"
            else -> browser ?: system ?: "还没有节点"
        }
    }

    private fun sideSummary(
        label: String,
        enabled: Boolean,
        mode: RouteMode,
        chainEnabled: Boolean,
    ): String {
        if (!enabled) return "$label 关"
        val parts = mutableListOf("$label 开", mode.label)
        if (chainEnabled) parts += "链式"
        return parts.joinToString(" · ")
    }

    /**
     * 状态卡副标题（总览）：一眼看出哪边开着、各自模式/链式，
     * 末尾带连接状态。例「浏览器 开 · 分流 / 系统 开 · 全局
     * · 链式 · 已连接」；都关「浏览器 关 / 系统 关 · 未连接」。
     */
    fun statusCardSubtitle(
        browserEnabled: Boolean,
        browserMode: RouteMode,
        browserChainEnabled: Boolean,
        systemEnabled: Boolean,
        systemMode: RouteMode,
        systemChainEnabled: Boolean,
        statusText: String,
    ): String {
        val browser = sideSummary(
            "浏览器", browserEnabled, browserMode, browserChainEnabled,
        )
        val system = sideSummary(
            "系统", systemEnabled, systemMode, systemChainEnabled,
        )
        return "$browser / $system · $statusText"
    }

    /**
     * 每侧开关行副标题：开时「节点名 · 模式 [· 链式]」，
     * 关时「已关闭 · 节点名 · 模式」（预选也看得见）。
     */
    fun sideRowSubtitle(
        enabled: Boolean,
        nodeName: String?,
        mode: RouteMode,
        chainEnabled: Boolean,
    ): String {
        val parts = mutableListOf<String>()
        if (!enabled) parts += "已关闭"
        nodeName?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it }
        parts += mode.label
        if (chainEnabled) parts += "链式"
        return parts.joinToString(" · ")
    }

    /**
     * 节点行另一侧选中标记：编辑浏览器侧时，系统侧选中的
     * 节点标「系统已选」（反之「浏览器已选」），两侧选中
     * 状态同时看得见、互不冒充。未被另一侧选中返回空串。
     */
    fun otherSideSelectedMark(
        editSide: ProxySide,
        nodeId: String,
        browserSelectedId: String?,
        systemSelectedId: String?,
    ): String = when (editSide) {
        ProxySide.BROWSER ->
            if (nodeId == systemSelectedId) " · 系统已选" else ""
        ProxySide.SYSTEM ->
            if (nodeId == browserSelectedId) " · 浏览器已选" else ""
    }

    /** 主页代理入口图标色：任一侧开用开关蓝，关用次级灰。 */
    fun homeProxyIconColor(
        browserEnabled: Boolean,
        systemEnabled: Boolean,
        dark: Boolean,
    ): Int = if (anyOn(browserEnabled, systemEnabled)) {
        blueSwitchOnColor(dark)
    } else {
        if (dark) 0xFF8E8E93.toInt() else 0xFF636366.toInt()
    }

    /**
     * 浏览器代理连接通知（v0.2.21 语义）：浏览器侧开着
     * （单独开或与系统同时开）+ 设置开 + 浏览器侧内核已
     * 连接才显示「已连接」（节点不通显示「节点不通」）；
     * 只开系统时由 VPN 前台通知覆盖，不重复显示。
     */
    fun browserProxyNotification(
        browserEnabled: Boolean,
        enabledInSettings: Boolean,
        browserCoreStarted: Boolean,
        nodeUnhealthy: Boolean,
    ): String? {
        if (!browserEnabled || !enabledInSettings) return null
        if (!browserCoreStarted) return null
        return if (nodeUnhealthy) "节点不通" else "已连接"
    }

    /** 系统 VPN 前台通知文案：能看出浏览器侧是否也开着。 */
    fun vpnNotificationText(
        browserEnabled: Boolean,
        systemEnabled: Boolean,
    ): String = when {
        systemEnabled && browserEnabled -> "浏览器+系统 · 已连接"
        systemEnabled -> "系统代理 · 已连接"
        else -> "系统代理"
    }
}
