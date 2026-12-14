package com.diga.gecko.core

import android.content.Context
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.NodeStore
import com.diga.gecko.data.RouteMode
import com.diga.gecko.data.SubscriptionLogic
import com.diga.gecko.parser.LinkParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.thread

/**
 * 火狐版代理编排：Gecko prefs 静态指向固定本地 mixed 端口，内核常驻。
 * v0.2.20 混合式单范围语义：关 / 仅浏览器 / 全局系统三选一，
 * 一套节点选择（两侧字段镜像同步）。v0.2.27 标题小开关双开：
 * 浏览器+系统同时开、共用同一套选择，底层单范围记住开双开
 * 前状态，关双开回落该单范围（语义见 V0227Logic）。
 * 底层仍是双入站引擎：仅浏览器 = 浏览器入站走节点；
 * 全局系统 = TUN 走节点、浏览器入口按系统侧接管；
 * 关 = 浏览器入口 direct 出站。旧 browserEnabled/systemEnabled
 * 标志由 scope 派生保留（VPN 服务/接管逻辑沿用）。
 * 切换范围/节点/模式只重建内核配置，Gecko runtime 不重启；
 * 内核重建失败时端口无人监听，Gecko 连接失败（fail-closed，不直连）。
 */
class ProxyManager(private val context: Context) {

    private val store = NodeStore(context)
    var state: NodeStore.State = store.load()
        private set

    private val prefs =
        context.getSharedPreferences("gecko", Context.MODE_PRIVATE)

    /**
     * 浏览器标志（scope 派生镜像）：每次变化落盘，镜像到
     * ServiceState 供 VPN 被顶掉时服务内重建判定。
     */
    var browserEnabled: Boolean = false
        set(value) {
            field = value
            prefs.edit()
                .putBoolean(V0218Logic.PREF_BROWSER_ENABLED, value)
                .apply()
            ServiceState.setBrowserEnabled(value)
        }

    /** 恢复被阻止时的提示文案（UI 启动时读一次 toast），null 无。 */
    var browserRestoreNote: String? = null
        private set

    /**
     * v0.2.20 单范围：关 / 仅浏览器 / 全局系统。
     * 持久化在 prefs；老双开关首次升级按 V0220Logic.migrateScope
     * 迁移（双开优先全局系统），统一选择取对应侧并镜像两侧。
     */
    var scope: ProxyScope = ProxyScope.OFF
        private set

    /** 上次非关范围（总开关重开时回到它），默认仅浏览器。 */
    var lastScope: ProxyScope = ProxyScope.BROWSER
        private set

    /**
     * v0.2.27 双开：浏览器+系统同时开，共用同一套选择。
     * scope 仍是底层单范围（开双开前状态），双开时两标志
     * 恒 true；关双开回落 scope。
     */
    var dualEnabled: Boolean = false
        private set

    /** 总开关关之前是否双开（重开恢复双开用）。 */
    var lastDual: Boolean = false
        private set

    /** 任一侧开着（双开或单范围非关）。 */
    fun isProxyOn(): Boolean = V0227Logic.anyOn(scope, dualEnabled)

    init {
        val persistedBrowser = prefs.getBoolean(
            V0218Logic.PREF_BROWSER_ENABLED, false,
        )
        val persistedSystem = state.systemEnabled
        val persistedScope = prefs.getString(
            V0220Logic.PREF_PROXY_SCOPE, null,
        )?.let { runCatching { ProxyScope.valueOf(it) }.getOrNull() }
        val persistedDual = prefs.getBoolean(
            V0227Logic.PREF_DUAL_ENABLED, false,
        )
        lastDual = prefs.getBoolean(V0227Logic.PREF_LAST_DUAL, false)
        val migrated = if (persistedScope == null) {
            // 首次升级：双开优先全局系统，统一选择取系统侧；
            // 只开浏览器/双关取浏览器侧（见 V0220Logic 注释）
            val source = V0220Logic.migrationSourceSide(persistedSystem)
            unifySelection(source)
            V0220Logic.migrateScope(persistedBrowser, persistedSystem)
        } else {
            // 已有范围：与旧标志对账（被顶掉只清了标志时回落关），
            // 选择以当前范围侧为准重新镜像，防导入旧备份两侧分叉
            val reconciled = V0220Logic.reconcileScope(
                persistedScope, persistedBrowser, persistedSystem,
            )
            unifySelection(
                V0220Logic.activeSide(reconciled) ?: ProxySide.BROWSER,
            )
            reconciled
        }
        // v0.2.27 双开对账：双开持久化与旧双标志不一致时以
        // 标志为准（进程不在时 VPN 被顶掉只清系统标志，回落
        // 仅浏览器不复活系统侧；双标志都在才保持双开）
        scope = migrated
        when (V0227Logic.reconcileDual(
            persistedDual, persistedBrowser, persistedSystem,
        )) {
            V0227Logic.DualReconcile.KEEP_DUAL -> dualEnabled = true
            V0227Logic.DualReconcile.FALLBACK_BROWSER ->
                scope = ProxyScope.BROWSER
            V0227Logic.DualReconcile.FALLBACK_SYSTEM ->
                scope = ProxyScope.SYSTEM
            V0227Logic.DualReconcile.OFF -> scope = ProxyScope.OFF
            null -> Unit
        }
        // 恢复校验：开着但无节点/自动模式选不齐 -> 恢复为关并提示，
        // 不假装开着（同 v0.2.18 浏览器开关恢复语义，扩到双开）
        if (isProxyOn() && state.nodes.isEmpty()) {
            browserRestoreNote =
                "代理上次开着，但现在没有节点，已恢复为关闭"
            scope = ProxyScope.OFF
            dualEnabled = false
        } else if (isProxyOn()) {
            val error = autoModeError(ProxySide.BROWSER)
            if (error != null) {
                browserRestoreNote =
                    "代理上次开着，但$error，已恢复为关闭"
                scope = ProxyScope.OFF
                dualEnabled = false
            }
        }
        lastScope = V0220Logic.reopenScope(
            prefs.getString(V0220Logic.PREF_LAST_SCOPE, null)
                ?.let { runCatching { ProxyScope.valueOf(it) }.getOrNull() }
                ?: scope,
        )
        applyScopeFlags()
    }

    /** 把某一侧选择镜像到两侧（一套选择语义），落盘。 */
    private fun unifySelection(source: ProxySide) {
        val sel = if (source == ProxySide.BROWSER) {
            state.browserSelection
        } else {
            state.systemSelection
        }
        state = state.copy(
            selectedId = sel.selectedId,
            routeMode = sel.routeMode,
            domesticId = sel.domesticId,
            foreignId = sel.foreignId,
            browserChainEnabled = sel.chainEnabled,
            systemSelectedId = sel.selectedId,
            systemRouteMode = sel.routeMode,
            systemDomesticId = sel.domesticId,
            systemForeignId = sel.foreignId,
            systemChainEnabled = sel.chainEnabled,
        )
        save()
    }

    /** scope+双开落到旧双标志 + prefs（init 与切换共用）。 */
    private fun applyScopeFlags() {
        browserEnabled = V0227Logic.browserFlag(scope, dualEnabled)
        val systemFlag = V0227Logic.systemFlag(scope, dualEnabled)
        if (state.systemEnabled != systemFlag) {
            state = state.copy(systemEnabled = systemFlag)
            save()
        }
        prefs.edit()
            .putString(V0220Logic.PREF_PROXY_SCOPE, scope.name)
            .putString(V0220Logic.PREF_LAST_SCOPE, lastScope.name)
            .putBoolean(V0227Logic.PREF_DUAL_ENABLED, dualEnabled)
            .putBoolean(V0227Logic.PREF_LAST_DUAL, lastDual)
            .apply()
    }

    /**
     * 切换范围（单选语义）。开着（仅浏览器/全局系统）时先校验
     * 自动模式选齐，没选齐返回中文原因且不改状态；关永远成功。
     * 全局系统的 VPN 授权由 UI 在调用前处理（prepare 流程）。
     * 返回 null 表示成功，调用方随后 applyCore 生效。
     */
    fun setScope(newScope: ProxyScope): String? {
        if (newScope != ProxyScope.OFF) {
            if (state.nodes.isEmpty()) return "还没有节点，先导入节点"
            val error = autoModeError(
                V0220Logic.activeSide(newScope) ?: ProxySide.BROWSER,
            )
            if (error != null) return error
            lastScope = newScope
        }
        // 点三段选任一段退出双开、切到该单范围（v0.2.27）
        dualEnabled = false
        lastDual = false
        scope = newScope
        resetHealth()
        applyScopeFlags()
        return null
    }

    /**
     * v0.2.27 开/关双开。开：浏览器+系统同时开，共用同一套
     * 选择，底层单范围不变（记住开双开前状态）；先校验节点/
     * 自动模式，没选齐返回中文原因不改状态。系统侧 VPN 授权
     * 由 UI 在调用前处理（prepare 流程，拒绝不调用本方法，
     * 标题开关回弹不假开）。关：回落开双开前的单范围。
     * 返回 null 成功，调用方随后 applyCore 生效。
     */
    fun setDualEnabled(enabled: Boolean): String? {
        if (enabled) {
            if (state.nodes.isEmpty()) return "还没有节点，先导入节点"
            autoModeError(ProxySide.BROWSER)?.let { return it }
            if (scope != ProxyScope.OFF) lastScope = scope
            lastDual = true
        } else {
            lastDual = false
        }
        dualEnabled = enabled
        resetHealth()
        applyScopeFlags()
        return null
    }

    /**
     * 状态卡总开关：关 = 双开与单范围一起关（记住是否双开，
     * 重开恢复）；开 = 回到关之前状态（双开或上次单范围）。
     * 开双开时系统侧 VPN 授权由 UI 先处理。返回 null 成功。
     */
    fun setMasterEnabled(enabled: Boolean): String? {
        if (!enabled) {
            lastDual = dualEnabled
            if (scope != ProxyScope.OFF) lastScope = scope
            dualEnabled = false
            scope = ProxyScope.OFF
            resetHealth()
            applyScopeFlags()
            return null
        }
        return if (lastDual) {
            scope = lastScope
            setDualEnabled(true)
        } else {
            setScope(lastScope)
        }
    }

    val systemEnabled: Boolean get() = state.systemEnabled

    // ------------------------------------------------ v0.2.18 节点健康

    private val _health = MutableStateFlow(
        mapOf(
            ProxySide.BROWSER to V0218Logic.HealthSnapshot(),
            ProxySide.SYSTEM to V0218Logic.HealthSnapshot(),
        ),
    )

    /** 每侧健康快照流（测速结果推进，UI 读 hintText 显示「节点不通」）。 */
    val health: StateFlow<Map<ProxySide, V0218Logic.HealthSnapshot>> = _health

    /** 某侧当前健康快照。 */
    fun healthOf(side: ProxySide): V0218Logic.HealthSnapshot =
        _health.value[side] ?: V0218Logic.HealthSnapshot()

    /** 某侧「节点不通」提示文案，null 不提示。 */
    fun healthHint(side: ProxySide): String? = healthOf(side).hintText

    /** 自动重测是否被节流拦下（DOWN 后 30 秒内不自动重测）。 */
    fun shouldAutoRetestHealth(side: ProxySide): Boolean =
        V0218Logic.shouldRetestHealth(
            healthOf(side), System.currentTimeMillis(),
        )

    private fun recordHealth(side: ProxySide, latencyMs: Long?) {
        synchronized(_health) {
            _health.value = _health.value + (side to
                V0218Logic.healthAfterResult(
                    healthOf(side), latencyMs, System.currentTimeMillis(),
                ))
        }
    }

    /** 切换节点/模式/配置后旧健康结论作废，回到未知重新测。 */
    fun resetHealth(side: ProxySide? = null) {
        synchronized(_health) {
            _health.value = if (side == null) {
                mapOf(
                    ProxySide.BROWSER to V0218Logic.HealthSnapshot(),
                    ProxySide.SYSTEM to V0218Logic.HealthSnapshot(),
                )
            } else {
                _health.value + (side to V0218Logic.HealthSnapshot())
            }
        }
    }

    /** 固定 mixed 端口：首次随机生成后持久化，Gecko 配置文件引用它。 */
    val mixedPort: Int = run {
        var port = prefs.getInt("mixedPort", -1)
        if (port <= 0) {
            port = (20000..45000).random()
            prefs.edit().putInt("mixedPort", port).apply()
        }
        port
    }

    init {
        // v0.2.25 去 BT：清掉旧版 BT 入站端口残留
        if (prefs.contains("btPort")) {
            prefs.edit().remove("btPort").apply()
        }
    }

    @Volatile
    var applying: Boolean = false
        private set

    // v0.2.17 切换排队：进行中再来的 apply 不丢弃，合并重跑最新意图
    private val applyCoalescer = V0217Logic.ApplyCoalescer()
    private val pendingApplyCallbacks =
        mutableListOf<(String?) -> Unit>()

    fun save() {
        store.save(state)
    }

    /**
     * 整体替换状态并落盘（导入数据用）：只换 state + save，
     * 不自动重启内核，UI 随后自行 applyCoreThen 生效。
     * systemEnabled 等语义由导入逻辑保证，这里不做修正。
     */
    fun replaceState(newState: NodeStore.State) {
        state = newState
        // v0.2.20：一套选择语义，导入的旧双侧选择按其开关状态
        // 迁移统一（双开取系统侧），范围同步派生
        unifySelection(
            V0220Logic.migrationSourceSide(state.systemEnabled),
        )
        dualEnabled = false
        lastDual = false
        scope = V0220Logic.migrateScope(
            browserEnabled, state.systemEnabled,
        )
        if (scope != ProxyScope.OFF) lastScope = scope
        applyScopeFlags()
    }

    fun importText(text: String): String {
        val result = LinkParser.parseText(text)
        if (result.nodes.isEmpty()) {
            return "导入失败：" + (result.errors.firstOrNull() ?: "没有可识别的节点")
        }
        val nodes = state.nodes + result.nodes
        state = state.copy(
            nodes = nodes,
            selectedId = state.selectedId ?: result.nodes.first().id,
            systemSelectedId = state.systemSelectedId ?: result.nodes.first().id,
        )
        save()
        return "已导入 ${result.nodes.size} 个节点" +
            if (result.skipped > 0) "，跳过 ${result.skipped} 行" else ""
    }

    /** 节点详情保存：按 id 替换并持久化（选择/订阅来源不变）。 */
    fun updateNode(node: NodeProfile) {
        state = state.copy(
            nodes = state.nodes.map { if (it.id == node.id) node else it },
        )
        save()
    }

    fun deleteNode(id: String) {
        val nodes = state.nodes.filter { it.id != id }
        fun fix(sel: String?) = if (sel == id) nodes.firstOrNull()?.id else sel
        fun fixAuto(sel: String?) = if (sel == id) null else sel
        state = state.copy(
            nodes = nodes,
            selectedId = fix(state.selectedId),
            systemSelectedId = fix(state.systemSelectedId),
            domesticId = fixAuto(state.domesticId),
            foreignId = fixAuto(state.foreignId),
            systemDomesticId = fixAuto(state.systemDomesticId),
            systemForeignId = fixAuto(state.systemForeignId),
            // 链式的前置/落地被删 -> 该侧链式自动关，不生成坏配置
            browserChainEnabled = state.browserChainEnabled &&
                state.domesticId != id && state.foreignId != id,
            systemChainEnabled = state.systemChainEnabled &&
                state.systemDomesticId != id && state.systemForeignId != id,
        )
        save()
    }

    /**
     * 选节点（一套选择，两侧镜像）。side 参数保留兼容旧调用，
     * v0.2.20 起忽略：范围切换不换节点，所见即所得。
     */
    fun select(side: ProxySide, id: String) {
        resetHealth()
        state = state.copy(selectedId = id, systemSelectedId = id)
        save()
    }

    fun setMode(side: ProxySide, mode: RouteMode) {
        resetHealth()
        state = state.copy(routeMode = mode, systemRouteMode = mode)
        save()
    }

    fun setAutoNode(side: ProxySide, domestic: Boolean, id: String) {
        resetHealth()
        state = if (domestic) {
            state.copy(domesticId = id, systemDomesticId = id)
        } else {
            state.copy(foreignId = id, systemForeignId = id)
        }
        // 链式开着时改选导致组合无效（选重/协议不兼容）-> 自动关链，
        // UI 在调用前对比 chainEnabled 变化给用户提示，不静默坏配置
        if (chainEnabled(side) && chainError(side) != null) {
            state = state.copy(
                browserChainEnabled = false,
                systemChainEnabled = false,
            )
        }
        save()
    }

    /** 链式开关当前状态（一套选择，两侧镜像一致）。 */
    fun chainEnabled(side: ProxySide): Boolean = state.browserChainEnabled

    /** 该侧按当前国内/国外选择开链式的校验错误，null 表示可开。 */
    fun chainError(side: ProxySide): String? {
        val sel = if (side == ProxySide.BROWSER) {
            state.browserSelection
        } else {
            state.systemSelection
        }
        return V0211Logic.chainError(
            nodeById(sel.domesticId), nodeById(sel.foreignId),
        )
    }

    /**
     * 开/关该侧链式。开启时先校验（未选齐/选重/协议不兼容都阻止并
     * 返回中文原因，不落盘）；关闭永远成功。返回 null 表示成功。
     */
    fun setChainEnabled(side: ProxySide, enabled: Boolean): String? {
        if (enabled) {
            val error = chainError(side)
            if (error != null) return error
        }
        state = state.copy(
            browserChainEnabled = enabled,
            systemChainEnabled = enabled,
        )
        save()
        return null
    }

    /**
     * 旧入口兼容：系统开关变化同步范围（开=全局系统，关且
     * 当前是全局系统=关）。VPN 被顶掉/授权拒绝走关这里：
     * 双开回落仅浏览器（浏览器侧保持），授权拒绝时系统侧
     * 本来没开、不误关浏览器（见 V0227Logic）。
     */
    fun setSystemEnabled(enabled: Boolean) {
        if (enabled) {
            if (!dualEnabled) {
                scope = ProxyScope.SYSTEM
                lastScope = ProxyScope.SYSTEM
            }
        } else {
            scope = V0227Logic.scopeAfterSystemRevoked(scope, dualEnabled)
            if (dualEnabled) {
                dualEnabled = false
                lastDual = false
                lastScope = ProxyScope.BROWSER
            }
        }
        applyScopeFlags()
    }

    /** 旧入口兼容：浏览器开关变化同步范围（双开时关浏览器回落全局系统）。 */
    fun setBrowserEnabledCompat(enabled: Boolean) {
        if (enabled) {
            if (!dualEnabled) {
                scope = ProxyScope.BROWSER
                lastScope = ProxyScope.BROWSER
            }
        } else if (dualEnabled) {
            dualEnabled = false
            lastDual = false
            scope = ProxyScope.SYSTEM
            lastScope = ProxyScope.SYSTEM
        } else if (scope == ProxyScope.BROWSER) {
            scope = ProxyScope.OFF
        }
        applyScopeFlags()
    }

    /** 当前生效节点（状态卡显示）：自动/链式看国外落地，其余看选中。 */
    fun currentNode(): NodeProfile? {
        val sel = state.browserSelection
        return if (sel.chainEnabled || sel.routeMode == RouteMode.AUTO) {
            nodeById(sel.foreignId) ?: nodeById(sel.selectedId)
        } else {
            nodeById(sel.selectedId) ?: state.nodes.firstOrNull()
        }
    }

    fun nodeById(id: String?): NodeProfile? =
        state.nodes.firstOrNull { it.id == id }

    /**
     * App 自发请求（下载/翻译/图标/订阅）的统一路由：永远经内核固定
     * mixed 端口。浏览器开关关时内核浏览器入口是 direct 出站，请求照常
     * 直连出去；内核挂了端口无人监听，请求直接失败，绝不绕过内核直连
     * （fail-closed，同 Gecko prefs 的语义）。
     */
    // v0.2.20：去掉本机端口账密锁（真机 407 弹窗且连不上网，
    // 迪迦要求去掉），恢复无认证 SOCKS 入站
    fun appRoute(): ProxyRoute = ProxyRoute.Socks(mixedPort)

    /** 该侧自动模式校验错误（UI 点自动/开开关前提示用），null 可开。 */
    fun autoModeError(side: ProxySide): String? {
        val sel = if (side == ProxySide.BROWSER) {
            state.browserSelection
        } else {
            state.systemSelection
        }
        if (sel.routeMode != RouteMode.AUTO) return null
        return V0217Logic.autoModeError(
            nodeById(sel.domesticId), nodeById(sel.foreignId),
        )
    }

    /**
     * 订阅开关（照搬 z 语义）：关时订阅节点保留、照常可选，只停 24h
     * 自动更新；不影响节点可选范围，ConfigBuilder 无需感知，
     * 因此切换后不需要 applyCore。开时调用方自行检查到期订阅并
     * 逐个 updateSubscription（z 的 maybeAutoUpdateSubscriptions）。
     */
    fun setSubscriptionEnabled(enabled: Boolean) {
        state = state.copy(subscriptionEnabled = enabled)
        save()
    }

    /**
     * 新增订阅并落盘，返回新订阅 id。只存不拉取，调用方随后
     * updateSubscription(id) 拉节点。名称为空时只用主机名，
     * 不把可能含 token 的完整链接显示出来（同 z）。
     */
    fun addSubscription(url: String, name: String): String {
        val trimmed = url.trim()
        val sub = NodeStore.Subscription(
            id = java.util.UUID.randomUUID().toString(),
            url = trimmed,
            name = name.trim().ifBlank {
                runCatching { java.net.URI(trimmed).host }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "订阅"
            },
            updatedAt = 0,
        )
        state = state.copy(subscriptions = state.subscriptions + sub)
        save()
        return sub.id
    }

    /** 删除订阅及其名下节点；两侧选中被删回退剩余第一个，国内/国外置空。 */
    fun removeSubscription(id: String) {
        val removedIds = state.nodes
            .filter { it.subscriptionId == id }
            .map { it.id }
            .toSet()
        val remaining = state.nodes.filter { it.subscriptionId != id }
        fun fix(sel: String?) =
            if (sel != null && sel in removedIds) remaining.firstOrNull()?.id else sel
        fun fixAuto(sel: String?) =
            if (sel != null && sel in removedIds) null else sel
        state = state.copy(
            nodes = remaining,
            subscriptions = state.subscriptions.filter { it.id != id },
            selectedId = fix(state.selectedId),
            systemSelectedId = fix(state.systemSelectedId),
            domesticId = fixAuto(state.domesticId),
            foreignId = fixAuto(state.foreignId),
            systemDomesticId = fixAuto(state.systemDomesticId),
            systemForeignId = fixAuto(state.systemForeignId),
            browserChainEnabled = state.browserChainEnabled &&
                state.domesticId !in removedIds &&
                state.foreignId !in removedIds,
            systemChainEnabled = state.systemChainEnabled &&
                state.systemDomesticId !in removedIds &&
                state.systemForeignId !in removedIds,
        )
        save()
    }

    /**
     * 拉取并更新订阅（IO 线程，回调不在主线程，同 applyCore 约定）。
     * 经内核 mixed 端口拉取（浏览器关时 direct 出站，内核挂了直接失败，
     * 不绕过内核）；订阅链接绝不进日志/错误信息。
     * 解析不到节点算失败，不清空旧节点。成功后合并节点、remap 两侧
     * selected/domestic/foreign 与流量统计，更新 updatedAt 并落盘；
     * 若当前生效节点被换掉，调用方应再 applyCore。
     * 回调 null = 成功，否则错误描述（不含链接）。
     */
    fun updateSubscription(id: String, onDone: (String?) -> Unit) {
        thread(name = "subscription-update") {
            val sub = state.subscriptions.firstOrNull { it.id == id }
            if (sub == null) {
                onDone("订阅不存在")
                return@thread
            }
            val error = runCatching {
                val text = ProxyHttp.getText(
                    url = sub.url,
                    route = appRoute(),
                    userAgent = "f/0.2.0",
                )
                val parsed = LinkParser.parseText(text)
                check(parsed.nodes.isNotEmpty()) { "订阅内容里没有可用的节点" }
                // 合并时读最新 state，避免拉取期间 UI 改动被覆盖
                synchronized(this) {
                    val merged = SubscriptionLogic.replaceSubscriptionNodes(
                        existing = state.nodes,
                        subscriptionId = id,
                        newNodes = parsed.nodes,
                        selectedId = state.selectedId,
                        domesticId = state.domesticId,
                        foreignId = state.foreignId,
                    )
                    // 系统侧选择同步迁移：id 映射命中换新 id，被删回落/置空
                    fun remap(sel: String?): String? =
                        sel?.let { merged.idMapping[it] ?: it }
                            ?.takeIf { mapped -> merged.nodes.any { it.id == mapped } }
                    val traffic = if (merged.idMapping.isEmpty()) {
                        state.traffic
                    } else {
                        state.traffic.entries.associate { (nodeId, t) ->
                            (merged.idMapping[nodeId] ?: nodeId) to t
                        }
                    }
                    state = state.copy(
                        nodes = merged.nodes,
                        selectedId = merged.selectedId,
                        domesticId = merged.domesticId,
                        foreignId = merged.foreignId,
                        systemSelectedId = remap(state.systemSelectedId)
                            ?: merged.nodes.firstOrNull()?.id,
                        systemDomesticId = remap(state.systemDomesticId),
                        systemForeignId = remap(state.systemForeignId),
                        // 订阅更新后链式组合可能失效（节点被换/协议变化）：
                        // 先保留，下面统一校验，失效自动关链
                        browserChainEnabled = state.browserChainEnabled,
                        systemChainEnabled = state.systemChainEnabled,
                        traffic = traffic,
                        subscriptions = state.subscriptions.map {
                            if (it.id == id) {
                                it.copy(updatedAt = System.currentTimeMillis())
                            } else {
                                it
                            }
                        },
                    )
                    if (state.browserChainEnabled &&
                        chainError(ProxySide.BROWSER) != null
                    ) {
                        state = state.copy(browserChainEnabled = false)
                    }
                    if (state.systemChainEnabled &&
                        chainError(ProxySide.SYSTEM) != null
                    ) {
                        state = state.copy(systemChainEnabled = false)
                    }
                    save()
                }
            }.exceptionOrNull()?.let { e -> sanitizeError(e, sub.url) }
            onDone(error)
        }
    }

    /** 错误信息脱敏：订阅链接（含 token）绝不出现在回调/日志里。 */
    private fun sanitizeError(e: Throwable, url: String): String {
        val message = e.message ?: return "网络错误"
        // URISyntaxException 等异常信息会带上完整链接，直接换成通用描述
        if (message.contains(url) || message.contains("://")) return "网络错误"
        return message
    }

    /**
     * 经内核测 generate_204 延迟（IO 线程，回调不在主线程）。
     * 旧入口：测当前生效侧（浏览器开测浏览器侧，只开系统测系统侧，
     * 双关回调 null）。主页延迟数字用它。
     */
    fun measureLatency(onDone: (Long?) -> Unit) {
        val side = DualProxyLogic.effectiveBrowserSide(
            browserEnabled, systemEnabled,
        )
        if (side == null) {
            thread(name = "latency-measure") { onDone(null) }
            return
        }
        measureLatency(side, onDone)
    }

    /**
     * 测某一侧的 generate_204 延迟（v0.2.11 分侧测速）。
     * 经 Clash API /proxies/{tag}/delay 按出站 tag 测：内核以该侧
     * 出站为 dialer 请求 generate_204，链式时出站带 detour，测的
     * 是整条链；双开不同节点时两 tag 不同，绝不测串。Clash API
     * 本就随配置生成（随机回环端口），不新增入站、配置不变。
     * 该侧没开直接回调 null（UI 显示 --，不测）。
     *
     * WireGuard 例外：WG 是 endpoint 不在 Clash outbound 表里，
     * /proxies/{tag}/delay 会 404。此时回退旧路径（经 mixed 入口
     * 请求 generate_204），但只在该侧正是浏览器入口生效侧时才测
     * （浏览器开测浏览器 WG、只开系统测系统 WG 接管路径）；双开且
     * 系统侧是 WG 时无法与浏览器侧分离，回调 null 显示 --，不假装
     * 测了系统侧。内核挂了/端口未就绪回调 null，不直连回退。
     */
    fun measureLatency(side: ProxySide, onDone: (Long?) -> Unit) {
        thread(name = "latency-measure-${side.name.lowercase()}") {
            val enabled = if (side == ProxySide.BROWSER) {
                browserEnabled
            } else {
                systemEnabled
            }
            if (!enabled) {
                onDone(null)
                return@thread
            }
            val sel = if (side == ProxySide.BROWSER) {
                state.browserSelection
            } else {
                state.systemSelection
            }
            val exitNode = if (sel.chainEnabled) {
                nodeById(sel.foreignId)
            } else if (sel.routeMode == RouteMode.AUTO) {
                nodeById(sel.foreignId) ?: nodeById(sel.selectedId)
            } else {
                nodeById(sel.selectedId) ?: state.nodes.firstOrNull()
            }
            // attempted=false 表示根本没测成（WG 双开无法分离/
            // Clash 端口未就绪），不记健康失败，避免误报不通
            val (result, attempted) = if (
                exitNode?.protocol ==
                com.diga.gecko.data.Protocol.WIREGUARD
            ) {
                measureWireGuardLatency(side)
            } else {
                measureClashDelay(side)
            }
            if (attempted) recordHealth(side, result)
            onDone(result)
        }
    }

    /**
     * Clash API 按出站测延迟；返回 (延迟, 是否真测了)。
     * 端口未就绪 = 没测（内核没起来，不是节点不通）；
     * 请求发出后失败/超时 = 真测不通，记健康失败。
     */
    private fun measureClashDelay(side: ProxySide): Pair<Long?, Boolean> {
        val port = CoreController.clashApiPort
        if (port <= 0) return null to false
        val delay = runCatching {
            val url = java.net.URL(
                "http://127.0.0.1:$port" + V0211Logic.clashDelayPath(side),
            )
            val conn = url.openConnection(java.net.Proxy.NO_PROXY)
                as java.net.HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 6000
            conn.requestMethod = "GET"
            // v0.2.17 Clash API secret 认证
            conn.setRequestProperty(
                "Authorization",
                V0217Logic.clashAuthHeader(
                    V0217Logic.LocalProxyAuth.clashSecret,
                ),
            )
            try {
                if (conn.responseCode != 200) return@runCatching null
                val body = conn.inputStream.bufferedReader().readText()
                val delay = org.json.JSONObject(body).optLong("delay", -1)
                if (delay > 0) delay else null
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
        return delay to true
    }

    /** WireGuard 出口的延迟回退路径（见 measureLatency(side) 说明）。 */
    private fun measureWireGuardLatency(
        side: ProxySide,
    ): Pair<Long?, Boolean> {
        val effective = DualProxyLogic.effectiveBrowserSide(
            browserEnabled, systemEnabled,
        )
        if (effective != side) return null to false
        val delay = runCatching {
            val start = System.nanoTime()
            val response = ProxyHttp.openGet(
                url = V0211Logic.LATENCY_URL,
                route = appRoute(),
                userAgent = TranslateLogic.CHROME_UA,
                connectTimeoutMs = 5000,
                readTimeoutMs = 5000,
            )
            try {
                check(response.status == 204) { "HTTP ${response.status}" }
                (System.nanoTime() - start) / 1_000_000
            } finally {
                response.close()
            }
        }.getOrNull()
        return delay to true
    }

    private fun sideConfig(side: ProxySide): ConfigBuilder.SideConfig? {
        val sel = if (side == ProxySide.BROWSER) {
            state.browserSelection
        } else {
            state.systemSelection
        }
        val node = nodeById(sel.selectedId) ?: state.nodes.firstOrNull()
            ?: return null
        return ConfigBuilder.SideConfig(
            node = node,
            routeMode = sel.routeMode,
            domesticNode = nodeById(sel.domesticId),
            foreignNode = nodeById(sel.foreignId),
            chainEnabled = sel.chainEnabled,
        )
    }

    /**
     * 按当前双开关重建内核（IO 线程，回调不在主线程）。
     * v0.2.17 切换排队：切换进行中再点开关/切节点/订阅更新
     * 撞上时不丢弃，合并成一轮按最新意图重跑，所有回调拿到
     * 最终结果，界面与实际配置最终一致。
     * 系统侧开时等 VpnService 真注册就绪再启动（不再靠 UI 猜
     * 0.6 秒），超时明确报错；自动模式/链式校验在停旧内核前
     * 完成（CoreController 先组配置后停旧核）。
     * 返回 null 成功，否则错误信息。
     */
    fun applyCore(onDone: (String?) -> Unit) {
        synchronized(pendingApplyCallbacks) {
            pendingApplyCallbacks += onDone
        }
        if (!applyCoalescer.request()) {
            // 已有切换在跑：意图已排队，当前轮结束会重跑最新状态
            return
        }
        applying = true
        thread(name = "core-apply") {
            var error: String? = null
            while (true) {
                error = runCatching { doApplyCore() }
                    .exceptionOrNull()?.let { e ->
                        ServiceState.setError(e.message)
                        if (browserEnabled) {
                            ServiceState.setStatus(ConnectionStatus.STOPPED)
                        }
                        if (systemEnabled) {
                            ServiceState.setSystemStatus(
                                ConnectionStatus.STOPPED,
                            )
                        }
                        e.message ?: e.javaClass.simpleName
                    }
                if (!applyCoalescer.finishRound()) break
                // 防抖：连点开关合并成一轮，不反复重启内核
                Thread.sleep(V0217Logic.APPLY_DEBOUNCE_MS)
            }
            applying = false
            val callbacks = synchronized(pendingApplyCallbacks) {
                val copy = pendingApplyCallbacks.toList()
                pendingApplyCallbacks.clear()
                copy
            }
            callbacks.forEach { runCatching { it(error) } }
        }
    }

    /** 单轮内核重建（applyCore 队列线程内调用）。 */
    private fun doApplyCore() {
        // 快照最新意图：排队重跑时读到的是用户最后的选择
        val browserOn: Boolean
        val systemOn: Boolean
        synchronized(this) {
            browserOn = browserEnabled
            systemOn = systemEnabled
        }
        val effective = DualProxyLogic.effectiveBrowserSide(
            browserOn, systemOn,
        )
        val browserConfig = when (effective) {
            null -> ConfigBuilder.SideConfig(direct = true)
            ProxySide.BROWSER -> sideConfig(ProxySide.BROWSER)
                ?: error("还没有节点，先导入节点")
            ProxySide.SYSTEM -> sideConfig(ProxySide.SYSTEM)
                ?: error("还没有节点，先导入节点")
        }
        val systemConfig = if (systemOn) {
            sideConfig(ProxySide.SYSTEM) ?: error("还没有节点，先导入节点")
        } else {
            null
        }
        // 自动模式预校验：没选齐直接报错，旧内核不动、不悄悄变全局
        for (side in listOf(ProxySide.BROWSER, ProxySide.SYSTEM)) {
            val sideOn = if (side == ProxySide.BROWSER) {
                effective == ProxySide.BROWSER
            } else {
                systemOn
            }
            if (sideOn) {
                autoModeError(side)?.let { error(it) }
            }
        }
        if (systemOn) {
            // 等 VpnService 真就绪（注册回调），不再写死猜时间
            val deadline = System.currentTimeMillis() +
                V0217Logic.VPN_READY_TIMEOUT_MS
            while (!CoreController.isVpnServiceReady()) {
                if (System.currentTimeMillis() > deadline) {
                    error("系统代理服务启动超时，请重试")
                }
                Thread.sleep(V0217Logic.VPN_READY_POLL_MS)
            }
        }
        ServiceState.setStatus(
            if (browserOn) {
                ConnectionStatus.STARTING
            } else {
                ConnectionStatus.STOPPED
            },
        )
        if (systemOn) {
            ServiceState.setSystemStatus(ConnectionStatus.STARTING)
        }
        CoreController.start(
            context, browserConfig, systemConfig,
            fixedPort = mixedPort,
        )
        // 新配置生效：旧健康结论（可能属于旧节点）作废，
        // UI 随后自动测速会重新判定
        resetHealth()
        ServiceState.setStatus(
            if (browserOn) {
                ConnectionStatus.STARTED
            } else {
                ConnectionStatus.STOPPED
            },
        )
        ServiceState.setSystemStatus(
            if (systemOn) {
                ConnectionStatus.STARTED
            } else {
                ConnectionStatus.STOPPED
            },
        )
        CoreController.updateVpnNotification(
            when {
                systemOn && dualEnabled -> "浏览器+系统 · 已连接"
                systemOn -> "系统代理 · 已连接"
                else -> "系统代理"
            },
        )
    }
}
