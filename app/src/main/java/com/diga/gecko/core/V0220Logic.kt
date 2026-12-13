package com.diga.gecko.core

import com.diga.gecko.data.RouteMode

/**
 * v0.2.20 纯逻辑：代理界面改混合式（小火箭 + v2rayNG 混合，
 * 迪迦选定方案三）。双开关三页切换去掉，改单总开关 + 范围
 * 三段选（关 / 仅浏览器 / 全局系统）+ 一套节点选择。
 * 只依赖 java.* 与同包枚举，方便 JVM 单元测试。
 */

/** 代理范围：单选语义，系统与浏览器不再双开不同节点。 */
enum class ProxyScope(val label: String) {
    OFF("关"),
    BROWSER("仅浏览器"),
    SYSTEM("全局系统"),
}

object V0220Logic {

    /** 范围持久化 key（SharedPreferences "gecko"）。 */
    const val PREF_PROXY_SCOPE = "proxyScope"

    /** 上次非关范围 key：状态卡总开关重新打开时回到这个范围。 */
    const val PREF_LAST_SCOPE = "proxyLastScope"

    /**
     * 老双开关状态迁移到单范围：
     * - 双开 -> 全局系统（覆盖面最大，浏览器流量本就被系统侧
     *   接管或同节点，降为仅浏览器会让其他 App 静默直连，
     *   更危险；统一选择取系统侧那套）
     * - 只开系统 -> 全局系统（取系统侧选择）
     * - 只开浏览器 -> 仅浏览器（取浏览器侧选择）
     * - 双关 -> 关（取浏览器侧选择，下次打开默认仅浏览器）
     */
    fun migrateScope(
        browserEnabled: Boolean,
        systemEnabled: Boolean,
    ): ProxyScope = when {
        systemEnabled -> ProxyScope.SYSTEM
        browserEnabled -> ProxyScope.BROWSER
        else -> ProxyScope.OFF
    }

    /** 迁移时统一选择取哪一侧（与 migrateScope 同一判定）。 */
    fun migrationSourceSide(systemEnabled: Boolean): ProxySide =
        if (systemEnabled) ProxySide.SYSTEM else ProxySide.BROWSER

    /**
     * 已有范围持久化时与旧开关标志对账：范围说开着但对应标志
     * 已被清掉（系统 VPN 被其他 VPN 顶掉时服务内只清
     * systemEnabled、UI 不在前台没同步范围），以标志为准回落
     * 关，不在下次启动把已被顶掉的系统代理偷偷复活。
     */
    fun reconcileScope(
        persistedScope: ProxyScope,
        browserEnabled: Boolean,
        systemEnabled: Boolean,
    ): ProxyScope = when (persistedScope) {
        ProxyScope.SYSTEM ->
            if (systemEnabled) ProxyScope.SYSTEM else ProxyScope.OFF
        ProxyScope.BROWSER ->
            if (browserEnabled) ProxyScope.BROWSER else ProxyScope.OFF
        ProxyScope.OFF -> ProxyScope.OFF
    }

    /** 范围对应的旧双开关标志（内核/接管逻辑沿用双标志判定）。 */
    fun browserFlag(scope: ProxyScope): Boolean = scope == ProxyScope.BROWSER

    fun systemFlag(scope: ProxyScope): Boolean = scope == ProxyScope.SYSTEM

    /** 范围当前生效侧（测速/健康判定用），关时 null。 */
    fun activeSide(scope: ProxyScope): ProxySide? = when (scope) {
        ProxyScope.BROWSER -> ProxySide.BROWSER
        ProxyScope.SYSTEM -> ProxySide.SYSTEM
        ProxyScope.OFF -> null
    }

    /**
     * 总开关重新打开时回到哪个范围：记住的上次非关范围，
     * 没记过/记的是关则默认仅浏览器（不占系统 VPN）。
     */
    fun reopenScope(lastScope: ProxyScope?): ProxyScope =
        if (lastScope == ProxyScope.SYSTEM) ProxyScope.SYSTEM
        else ProxyScope.BROWSER

    /** 国内/国外双选行是否显示：自动模式或链式开着时才占地方。 */
    fun showAutoNodeRows(mode: RouteMode, chainEnabled: Boolean): Boolean =
        mode == RouteMode.AUTO || chainEnabled

    /**
     * 状态卡副标题：一眼看清范围 + 模式 + 连接状态。
     * statusText 由调用方按内核状态给（已连接/连接中/未连接）。
     */
    fun statusCardSubtitle(
        scope: ProxyScope,
        mode: RouteMode,
        chainEnabled: Boolean,
        statusText: String,
    ): String {
        if (scope == ProxyScope.OFF) return "已关闭 · 点开关开启"
        val parts = mutableListOf(scope.label, mode.label)
        if (chainEnabled) parts += "链式"
        parts += statusText
        return parts.joinToString(" · ")
    }

    /** 订阅入口行副标题：订阅数 + 节点数 + 自动更新状态。 */
    fun subscriptionEntrySubtitle(
        subscriptionCount: Int,
        nodeCount: Int,
        autoUpdateEnabled: Boolean,
    ): String {
        if (subscriptionCount <= 0) return "还没有订阅，点按添加"
        val auto = if (autoUpdateEnabled) "自动更新开" else "自动更新关"
        return "$subscriptionCount 个订阅 · $nodeCount 个节点 · $auto"
    }

    /**
     * 主页代理入口下方文字：只显示「代理」两个字，不再带
     * 浏览器/全局等范围后缀；开/关状态靠入口图标颜色区分
     * （见 [homeProxyIconColor]），范围细节进代理页看。
     */
    fun homeProxyStatus(scope: ProxyScope): String = "代理"

    /**
     * 主页代理入口图标色：开（任一范围）用代理开关红，
     * 关用次级灰，深浅模式都与主页纯色底对比可辨。
     */
    fun homeProxyIconColor(scope: ProxyScope, dark: Boolean): Int =
        if (scope == ProxyScope.OFF) {
            if (dark) 0xFF8E8E93.toInt() else 0xFF636366.toInt()
        } else {
            V0211Logic.proxySwitchOnColor(dark)
        }

    // ------------------------------------------------ 布局常量

    /** 状态卡内边距（dp）。 */
    const val STATUS_CARD_PADDING_DP = 16

    /** 状态卡圆角（dp）。 */
    const val STATUS_CARD_CORNER_DP = 14

    /** 范围/模式分段按钮高（dp），三等分不溢出窄屏。 */
    const val SEGMENT_BUTTON_DP = 40

    /** 分段行左右边距（dp）。 */
    const val SEGMENT_ROW_PADDING_DP = 12

    /**
     * 窄屏布局断言用：360dp 宽下分段按钮单格宽 =
     * (360 - 2*行边距 - 3*2*格边距) / 3，必须容得下
     * 「全局系统」四字（15sp 约 60dp）+ 呼吸空间。
     */
    fun segmentCellWidthDp(screenWidthDp: Int): Int =
        (screenWidthDp - 2 * SEGMENT_ROW_PADDING_DP - 3 * 2 * 4) / 3
}
