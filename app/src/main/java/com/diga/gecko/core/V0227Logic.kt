package com.diga.gecko.core

import com.diga.gecko.data.RouteMode

/**
 * v0.2.27 纯逻辑：代理页标题「代理」旁小开关 = 双开
 * （浏览器代理 + 系统代理同时开，两边共用同一套国内/国外
 * 节点、模式与链式设置，迪迦选定共用不各选）。
 *
 * 语义自洽设计：
 * - 双开是叠加层：底层单范围 [ProxyScope] 不变（记住开双开
 *   前的范围），双开时浏览器/系统两标志都为 true；关双开
 *   回到开双开前的单范围（从关开双开则回到关）。
 * - 范围三段选仍是单范围选择器：双开时「仅浏览器」与
 *   「全局系统」两段同时高亮（一眼看出两边都开）；点任一
 *   段退出双开、切到该单范围（含点「关」全关）。
 * - 状态卡总开关管全部：关 = 双开与单范围一起关（记住
 *   是否双开，重开恢复）；开 = 回到关之前状态。
 * - 系统侧被其他 VPN 顶掉：双开回落仅浏览器，浏览器侧
 *   保持不断，标题开关随之关闭不假显示。
 * 只依赖 java.* 与同包枚举，方便 JVM 单元测试。
 */
object V0227Logic {

    /** 双开持久化 key（SharedPreferences "gecko"）。 */
    const val PREF_DUAL_ENABLED = "proxyDualEnabled"

    /** 总开关关之前是否双开（重开恢复用）key。 */
    const val PREF_LAST_DUAL = "proxyLastDual"

    /** 双开时浏览器侧标志：恒开；非双开同单范围语义。 */
    fun browserFlag(scope: ProxyScope, dualEnabled: Boolean): Boolean =
        dualEnabled || V0220Logic.browserFlag(scope)

    /** 双开时系统侧标志：恒开；非双开同单范围语义。 */
    fun systemFlag(scope: ProxyScope, dualEnabled: Boolean): Boolean =
        dualEnabled || V0220Logic.systemFlag(scope)

    /** 任一侧开着（状态卡总开关/悬浮键/主页入口判定）。 */
    fun anyOn(scope: ProxyScope, dualEnabled: Boolean): Boolean =
        dualEnabled || scope != ProxyScope.OFF

    /**
     * 范围三段选高亮：双开时仅浏览器+全局系统两段同时高亮；
     * 非双开只有当前范围一段高亮（同 v0.2.20）。
     */
    fun segmentSelected(
        segment: ProxyScope,
        scope: ProxyScope,
        dualEnabled: Boolean,
    ): Boolean = if (dualEnabled) {
        segment != ProxyScope.OFF
    } else {
        segment == scope
    }

    /**
     * 状态卡副标题：双开显示「浏览器+系统 · 模式 [· 链式]
     * · 状态」；非双开同 v0.2.20 单范围文案。
     */
    fun statusCardSubtitle(
        scope: ProxyScope,
        dualEnabled: Boolean,
        mode: RouteMode,
        chainEnabled: Boolean,
        statusText: String,
    ): String {
        if (!dualEnabled) {
            return V0220Logic.statusCardSubtitle(
                scope, mode, chainEnabled, statusText,
            )
        }
        val parts = mutableListOf("浏览器+系统", mode.label)
        if (chainEnabled) parts += "链式"
        parts += statusText
        return parts.joinToString(" · ")
    }

    /** 主页代理入口图标色：双开或任一单范围开都用代理红。 */
    fun homeProxyIconColor(
        scope: ProxyScope,
        dualEnabled: Boolean,
        dark: Boolean,
    ): Int = if (anyOn(scope, dualEnabled)) {
        V0211Logic.proxySwitchOnColor(dark)
    } else {
        if (dark) 0xFF8E8E93.toInt() else 0xFF636366.toInt()
    }

    /** 启动时双开与旧双标志对账结果。 */
    enum class DualReconcile {
        /** 双标志都在：双开保持。 */
        KEEP_DUAL,

        /** 系统标志被清（VPN 被顶掉）：回落仅浏览器。 */
        FALLBACK_BROWSER,

        /** 浏览器标志被清、系统还在：回落全局系统。 */
        FALLBACK_SYSTEM,

        /** 双标志都清：全关。 */
        OFF,
    }

    /**
     * 已有双开持久化时与旧开关标志对账（同 reconcileScope
     * 思路）：进程不在时系统 VPN 被顶掉只清了 systemEnabled，
     * 以标志为准回落，不在下次启动把系统代理偷偷复活，
     * 浏览器侧开着则保持。
     */
    fun reconcileDual(
        persistedDual: Boolean,
        browserEnabled: Boolean,
        systemEnabled: Boolean,
    ): DualReconcile? {
        if (!persistedDual) return null
        return when {
            browserEnabled && systemEnabled -> DualReconcile.KEEP_DUAL
            browserEnabled -> DualReconcile.FALLBACK_BROWSER
            systemEnabled -> DualReconcile.FALLBACK_SYSTEM
            else -> DualReconcile.OFF
        }
    }

    /**
     * 系统侧被顶掉/授权撤销后的范围回落：双开 -> 仅浏览器
     * （浏览器侧保持）；全局系统 -> 关；其余不变（授权拒绝时
     * 本来就没开系统侧，不误关浏览器）。
     */
    fun scopeAfterSystemRevoked(
        scope: ProxyScope,
        dualEnabled: Boolean,
    ): ProxyScope = when {
        dualEnabled -> ProxyScope.BROWSER
        scope == ProxyScope.SYSTEM -> ProxyScope.OFF
        else -> scope
    }

    /**
     * 浏览器代理连接通知（v0.2.21 语义扩展到双开）：浏览器
     * 侧开着（仅浏览器或双开）+ 设置开 + 浏览器侧内核已连接
     * 才显示「已连接」（节点不通显示「节点不通」）；只开
     * 全局系统时由 VPN 前台通知覆盖，不重复显示。
     */
    fun browserProxyNotification(
        scope: ProxyScope,
        dualEnabled: Boolean,
        enabledInSettings: Boolean,
        browserCoreStarted: Boolean,
        nodeName: String?,
        nodeUnhealthy: Boolean,
    ): String? = V0221Logic.browserProxyNotification(
        if (dualEnabled) ProxyScope.BROWSER else scope,
        enabledInSettings,
        browserCoreStarted,
        nodeName,
        nodeUnhealthy,
    )
}
