package com.diga.gecko.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Process
import android.system.OsConstants
import android.util.Log
import io.nekohasekai.libbox.BridgeOptions
import io.nekohasekai.libbox.BridgeSession
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.ConnectionOwner
import io.nekohasekai.libbox.ExchangeContext
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LocalDNSTransport
import io.nekohasekai.libbox.NeighborUpdateListener
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.PlatformUser
import io.nekohasekai.libbox.ShellSession
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import java.io.File
import java.net.Inet6Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import io.nekohasekai.libbox.NetworkInterface as LibboxNetworkInterface

/**
 * sing-box 内核控制器（v0.4.0 双开关）：单内核双入站。
 * 浏览器侧 mixed 入站绑 127.0.0.1 随机端口（WebView 经 ProxyController 接入，
 * 不占系统 VPN）；系统侧 TUN 入站经 BoxVpnService 建网卡代理全手机
 * （自身应用排除防回环，出站 protect() 绕过 VPN）。
 * 任一开关开内核运行，都关停内核；切换任一侧都重建配置重启内核
 * （另一侧会有短暂中断，浏览器侧由 UI 先指向死端口 fail-closed）。
 *
 * PlatformInterface 实现从 DigaBox 已验证的 BoxVpnService 移植；
 * openTun/protect 委托给已注册的 BoxVpnService 实例。
 */
object CoreController : PlatformInterface, CommandServerHandler {

    private const val TAG = "CoreController"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var commandServer: CommandServer? = null

    @Volatile
    var listenPort: Int = -1
        private set

    /** 当前内核 Clash API 回环端口（分侧测延迟用），未运行为 -1。 */
    @Volatile
    var clashApiPort: Int = -1
        private set

    /** 当前内核配置是否含 TUN 入站（系统侧开）。 */
    @Volatile
    var tunActive: Boolean = false
        private set

    @Volatile
    private var vpnService: BoxVpnService? = null

    // v0.2.18 切换优化：上次成功配置与入站结构，判定跳过/reload/
    // 全量（V0218Logic.switchPlan）。内核停/失败时清空。
    @Volatile
    private var lastConfig: String? = null

    @Volatile
    private var lastBrowserInbound: Boolean = false

    @Volatile
    private var lastSystemInbound: Boolean = false

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private fun context(): Context =
        appContext ?: error("CoreController 未初始化")

    fun registerVpnService(service: BoxVpnService) {
        vpnService = service
        ServiceState.setVpnServiceReady(true)
    }

    fun unregisterVpnService(service: BoxVpnService) {
        if (vpnService === service) {
            vpnService = null
            ServiceState.setVpnServiceReady(false)
        }
    }

    fun updateVpnNotification(text: String) {
        vpnService?.updateNotification(text)
    }

    /** VpnService 是否已注册就绪（系统代理启动时序判定用）。 */
    fun isVpnServiceReady(): Boolean = vpnService != null

    /**
     * 按双开关组合启动/重建内核。browser/system 为 null 表示该侧关闭；
     * 两侧都 null 等同 stop。返回浏览器侧 SOCKS 端口（浏览器关时 -1）。
     * 阻塞调用，放 IO 线程。失败抛异常且内核保持停止，调用方负责
     * fail-closed（浏览器侧保持死端口、系统侧开关回落）。
     */
    @Synchronized
    fun start(
        context: Context,
        browser: ConfigBuilder.SideConfig?,
        system: ConfigBuilder.SideConfig?,
        fixedPort: Int = -1,
    ): Int {
        appContext = context.applicationContext
        if (browser == null && system == null) {
            stopLocked()
            return -1
        }
        if (system != null && vpnService == null) {
            error("系统代理服务未就绪")
        }

        val logFile = File(context.getExternalFilesDir(null) ?: context.filesDir, "box.log")
        // v0.2.18 规则集：filesDir/ruleset 里应用内更新的有效
        // 文件保留，只在缺失/校验不过时才从 assets 回填内置；
        // 两边都不可用返回 null，ConfigBuilder 降级为不分流
        // 全走节点（fail closed，不直连泄漏）。
        val ruleSetDir = ensureRuleSetDir(context)

        val port = if (browser != null) {
            if (fixedPort > 0) fixedPort else pickFreePort()
        } else -1
        // 内核在跑时复用 Clash 端口：配置可逐字比对判未变，
        // 测速端口也稳定；没在跑才新挑随机端口。
        val clashPort = if (commandServer != null && clashApiPort > 0) {
            clashApiPort
        } else {
            pickFreePort()
        }
        // v0.2.17：先组装并校验新配置（自动模式/链式校验在此抛错），
        // 校验不过旧内核原样继续跑，不出现开关开着实际直连；
        // 本机 mixed 入站带随机账密、Clash API 带 secret。
        val config = ConfigBuilder.buildDual(
            browser = browser,
            system = system,
            logPath = logFile.absolutePath,
            ruleSetDir = ruleSetDir?.absolutePath,
            listenPort = if (port > 0) port else 2080,
            clashApiPort = clashPort,
            proxyUsername = V0217Logic.LocalProxyAuth.username,
            proxyPassword = V0217Logic.LocalProxyAuth.password,
            clashSecret = V0217Logic.LocalProxyAuth.clashSecret,
        )
        // v0.2.18 切换计划：配置未变跳过重启（重复 applyCore/
        // 只测速不重启）；入站结构不变走同 CommandServer 的
        // startOrReloadService（旧实例仍会被内核关闭重建，
        // 不是不断连热切，证据见 V0218Logic.SwitchPlan），
        // reload 失败回退下面全量重启；入站增减全量重启。
        // 排队语义不变：本函数仍在 applyCore 队列线程内串行。
        val plan = V0218Logic.switchPlan(
            coreRunning = commandServer != null,
            oldConfig = lastConfig,
            newConfig = config,
            oldBrowserInbound = lastBrowserInbound,
            oldSystemInbound = lastSystemInbound,
            newBrowserInbound = browser != null,
            newSystemInbound = system != null,
        )
        if (plan == V0218Logic.SwitchPlan.SKIP_UNCHANGED) {
            val socksOk = browser == null ||
                runCatching { verifySocksPort(port) }.isSuccess
            if (socksOk) {
                Log.i(TAG, "core config unchanged, skip restart")
                return port
            }
            Log.w(TAG, "core config unchanged but socks dead, restart")
        } else if (plan == V0218Logic.SwitchPlan.RELOAD_SAME_INBOUNDS) {
            val server = commandServer
            if (server != null) {
                val reloaded = runCatching {
                    server.startOrReloadService(config, OverrideOptions())
                    if (browser != null) verifySocksPort(port)
                }
                if (reloaded.isSuccess) {
                    listenPort = port
                    clashApiPort = clashPort
                    tunActive = system != null
                    lastConfig = config
                    lastBrowserInbound = browser != null
                    lastSystemInbound = system != null
                    Log.i(
                        TAG,
                        "core reloaded browser=${browser != null} " +
                            "system=${system != null} mixedPort=$port",
                    )
                    return port
                }
                Log.w(
                    TAG,
                    "core reload failed, fallback full restart: " +
                        reloaded.exceptionOrNull()?.message,
                )
                // reload 已关旧实例且新实例没起来：清状态走全量
                runCatching { server.closeService() }
                runCatching { server.close() }
                commandServer = null
                listenPort = -1
                clashApiPort = -1
                tunActive = false
                lastConfig = null
                vpnService?.closeTun()
            }
        }
        runCatching { logFile.delete() }

        // 配置合法才停旧内核；启动失败有限重试（TUN/端口瞬时冲突），
        // 仍失败抛错且内核保持停止，调用方 fail-closed 提示。
        var lastError: Exception? = null
        for (attempt in 0..V0217Logic.CORE_START_RETRIES) {
            if (attempt > 0) {
                Thread.sleep(V0217Logic.coreRetryDelayMs(attempt - 1))
                if (system != null && vpnService == null) {
                    error("系统代理服务未就绪")
                }
            }
            stopLocked()
            val server = CommandServer(this, this)
            try {
                server.start()
                commandServer = server
                tunActive = system != null
                server.startOrReloadService(config, OverrideOptions())
                if (browser != null) verifySocksPort(port)
                listenPort = port
                clashApiPort = clashPort
                lastConfig = config
                lastBrowserInbound = browser != null
                lastSystemInbound = system != null
                Log.i(
                    TAG,
                    "core started browser=${browser != null} " +
                        "system=${system != null} mixedPort=$port",
                )
                return port
            } catch (e: Exception) {
                lastError = e
                runCatching { server.closeService() }
                runCatching { server.close() }
                commandServer = null
                listenPort = -1
                clashApiPort = -1
                tunActive = false
                lastConfig = null
                vpnService?.closeTun()
                Log.w(TAG, "core start attempt $attempt failed: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("内核启动失败")
    }

    /** 规则集目录（应用内更新原子替换到这里，见 V0218Logic）。 */
    fun ruleSetDirFile(context: Context): File =
        File(context.filesDir, "ruleset")

    /**
     * 校验一个规则集文件（存在、大小、魔数/版本、zlib 完整），
     * 返回 null 可用，否则中文原因。UI 下载后替换前也可调
     * V0218Logic.validateRuleSetBytes 校验内存字节。
     */
    fun validateRuleSetFile(file: File): String? {
        if (!file.isFile) return "规则集文件不存在"
        val bytes = runCatching { file.readBytes() }.getOrNull()
            ?: return "规则集文件读不了"
        return V0218Logic.validateRuleSetBytes(bytes)
    }

    /**
     * 保证规则集目录可用：已有有效文件（应用内更新的）保留
     * 不冲掉；缺失/校验不过才从 assets 回填内置（先写临时
     * 文件校验再改名，不留半成品）；任一文件最终不可用
     * 返回 null，调用方降级不分流（全走节点，不泄漏）。
     */
    private fun ensureRuleSetDir(context: Context): File? {
        val dir = ruleSetDirFile(context).apply { mkdirs() }
        for (name in V0218Logic.RULESET_FILES) {
            val target = File(dir, name)
            if (validateRuleSetFile(target) == null) continue
            val restored = runCatching {
                val tmp = File(dir, "$name.tmp")
                context.assets.open("ruleset/$name").use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                }
                check(validateRuleSetFile(tmp) == null) { "内置规则集损坏" }
                check(tmp.renameTo(target)) { "规则集回填失败" }
            }
            if (restored.isFailure) {
                Log.w(
                    TAG,
                    "ruleset $name unavailable: " +
                        restored.exceptionOrNull()?.message,
                )
                runCatching { File(dir, "$name.tmp").delete() }
                return null
            }
            Log.i(TAG, "ruleset $name restored from assets")
        }
        return dir
    }

    /**
     * 进程被杀后 VPN 服务重启恢复：按持久化的系统侧选择只起系统代理
     * （浏览器开关不持久化，此时默认关）。阻塞调用，放 IO 线程。
     */
    @Synchronized
    fun restoreSystemOnly(context: Context): Boolean {
        val state = com.diga.gecko.data.NodeStore(context).load()
        if (!state.systemEnabled) return false
        val nodes = state.nodes
        val node = nodes.firstOrNull { it.id == state.systemSelectedId }
            ?: nodes.firstOrNull() ?: return false
        // v0.2.18 浏览器开关已持久化：上次开着就按浏览器侧
        // 选择恢复（双开语义），关着才按接管逻辑走系统选择。
        // 无 UI 进程恢复时自动模式选不齐则按接管走，不报错卡死。
        val prefs = context.getSharedPreferences("gecko", Context.MODE_PRIVATE)
        val browserNode = nodes.firstOrNull { it.id == state.selectedId }
            ?: nodes.firstOrNull()
        val browserAutoError = if (
            state.routeMode == com.diga.gecko.data.RouteMode.AUTO
        ) {
            V0217Logic.autoModeError(
                nodes.firstOrNull { it.id == state.domesticId },
                nodes.firstOrNull { it.id == state.foreignId },
            )
        } else {
            null
        }
        val restoreBrowser = V0218Logic.restoreDecision(
            persistedBrowserEnabled = prefs.getBoolean(
                V0218Logic.PREF_BROWSER_ENABLED, false,
            ),
            hasNode = browserNode != null,
            autoModeError = browserAutoError,
        ).browserEnabled && browserNode != null
        ServiceState.setBrowserEnabled(restoreBrowser)
        start(
            context,
            browser = if (restoreBrowser) {
                ConfigBuilder.SideConfig(
                    node = browserNode,
                    routeMode = state.routeMode,
                    domesticNode = nodes.firstOrNull { it.id == state.domesticId },
                    foreignNode = nodes.firstOrNull { it.id == state.foreignId },
                    chainEnabled = state.browserChainEnabled,
                )
            } else {
                // 火狐版浏览器入口常驻：只开系统时浏览器侧按接管
                // 走系统选择（同接管逻辑）
                ConfigBuilder.SideConfig(
                    node = node,
                    routeMode = state.systemRouteMode,
                    domesticNode = nodes.firstOrNull {
                        it.id == state.systemDomesticId
                    },
                    foreignNode = nodes.firstOrNull {
                        it.id == state.systemForeignId
                    },
                    chainEnabled = state.systemChainEnabled,
                )
            },
            system = ConfigBuilder.SideConfig(
                node = node,
                routeMode = state.systemRouteMode,
                domesticNode = nodes.firstOrNull { it.id == state.systemDomesticId },
                foreignNode = nodes.firstOrNull { it.id == state.systemForeignId },
                chainEnabled = state.systemChainEnabled,
            ),
            fixedPort = context.getSharedPreferences("gecko", Context.MODE_PRIVATE)
                .getInt("mixedPort", -1),
        )
        return true
    }

    /**
     * 让下次 start 不走「配置未变跳过」：规则集文件原地更新
     * （路径不变、配置字符串不变）后 UI 必须先调这个再
     * applyCore，否则新规则集不会被内核重新加载。
     */
    @Synchronized
    fun invalidateConfigCache() {
        lastConfig = null
    }

    @Synchronized
    fun stop() = stopLocked()

    private fun stopLocked() {
        val server = commandServer ?: run {
            listenPort = -1
            clashApiPort = -1
            tunActive = false
            lastConfig = null
            return
        }
        commandServer = null
        listenPort = -1
        clashApiPort = -1
        tunActive = false
        lastConfig = null
        runCatching { server.closeService() }
        runCatching { server.close() }
        // 内核关停后关 TUN fd（同 DigaBox stopBox 顺序）
        vpnService?.closeTun()
    }

    /** 随机高端口：先绑 0 让系统分配再释放，竞态窗口极小且 verifySocksPort 会兜底报错。 */
    private fun pickFreePort(): Int =
        ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { it.localPort }

    /** 轮询本地端口并做一次 SOCKS5 握手，确认 mixed 入站真的起来了。 */
    private fun verifySocksPort(port: Int) {
        val deadline = System.currentTimeMillis() + 5000
        var lastError: Exception? = null
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 500)
                    socket.soTimeout = 1000
                    // SOCKS5 问候带账密认证（v0.2.17 本机端口加锁）：
                    // 先报 USER-PASS 方法，再发随机账密验证入站真的起来
                    val out = socket.getOutputStream()
                    val input = socket.getInputStream()
                    out.write(byteArrayOf(0x05, 0x01, 0x02))
                    out.flush()
                    val resp = ByteArray(2)
                    var read = input.read(resp)
                    check(
                        read == 2 && resp[0] == 0x05.toByte() &&
                            resp[1] == 0x02.toByte(),
                    ) { "SOCKS5 握手异常" }
                    out.write(
                        ProxyHttp.socksAuthRequest(
                            V0217Logic.LocalProxyAuth.username,
                            V0217Logic.LocalProxyAuth.password,
                        ),
                    )
                    out.flush()
                    read = input.read(resp)
                    check(read == 2 && resp[1] == 0x00.toByte()) {
                        "SOCKS5 本机认证异常"
                    }
                }
                return
            } catch (e: Exception) {
                lastError = e
                Thread.sleep(150)
            }
        }
        throw IllegalStateException("本地代理端口 $port 未就绪：${lastError?.message}")
    }

    // ------------------------------------------- PlatformInterface 实现

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun autoDetectInterfaceControl(fd: Int) {
        // 系统侧开时内核出站必须绕过 VPN 本身防回环（同 DigaBox protect()）；
        // 仅浏览器侧时无 TUN，protect 无副作用/服务不存在则跳过。
        // 配置 auto_detect_interface=false，出站走系统默认路由。
        vpnService?.protect(fd)
    }

    override fun openTun(options: TunOptions): Int {
        val service = vpnService ?: error("系统代理服务未就绪，无法创建 TUN")
        return service.openTunInternal(options)
    }

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): ConnectionOwner {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) error("not supported")
        val connectivity = context().getSystemService(ConnectivityManager::class.java)
        val uid = connectivity.getConnectionOwnerUid(
            ipProtocol,
            InetSocketAddress(sourceAddress, sourcePort),
            InetSocketAddress(destinationAddress, destinationPort),
        )
        if (uid == Process.INVALID_UID) error("connection owner not found")
        return ConnectionOwner().apply {
            userId = uid
            userName = context().packageManager.getPackagesForUid(uid)?.firstOrNull() ?: ""
        }
    }

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        val connectivity = context().getSystemService(ConnectivityManager::class.java)
        fun report(network: Network?) {
            if (network == null) {
                listener.updateDefaultInterface("", -1, false, false)
                return
            }
            val networkCaps = connectivity.getNetworkCapabilities(network)
            if (networkCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) != true) {
                return
            }
            val linkProperties = connectivity.getLinkProperties(network) ?: return
            val name = linkProperties.interfaceName ?: return
            val index = runCatching { NetworkInterface.getByName(name)?.index ?: -1 }
                .getOrDefault(-1)
            val expensive = networkCaps.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
            ) == false
            listener.updateDefaultInterface(name, index, expensive, false)
        }
        report(connectivity.activeNetwork)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = report(network)
            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities,
            ) = report(network)
            override fun onLost(network: Network) =
                listener.updateDefaultInterface("", -1, false, false)
        }
        networkCallback = callback
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            connectivity.registerBestMatchingNetworkCallback(
                request,
                callback,
                android.os.Handler(android.os.Looper.getMainLooper()),
            )
        } else {
            connectivity.requestNetwork(request, callback)
        }
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        networkCallback?.let {
            runCatching {
                context().getSystemService(ConnectivityManager::class.java)
                    .unregisterNetworkCallback(it)
            }
        }
        networkCallback = null
    }

    override fun getInterfaces(): NetworkInterfaceIterator {
        val connectivity = context().getSystemService(ConnectivityManager::class.java)
        val javaInterfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        val result = mutableListOf<LibboxNetworkInterface>()
        for (network in connectivity.allNetworks) {
            val linkProperties = connectivity.getLinkProperties(network) ?: continue
            val caps = connectivity.getNetworkCapabilities(network) ?: continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
            val name = linkProperties.interfaceName ?: continue
            val javaInterface = javaInterfaces.find { it.name == name } ?: continue
            result += LibboxNetworkInterface().apply {
                this.name = name
                index = javaInterface.index
                setMTU(runCatching { javaInterface.mtu }.getOrDefault(1500))
                type = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                        Libbox.InterfaceTypeWIFI
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                        Libbox.InterfaceTypeCellular
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                        Libbox.InterfaceTypeEthernet
                    else -> Libbox.InterfaceTypeOther
                }
                setDNSServer(StringArray(
                    linkProperties.dnsServers.mapNotNull { it.hostAddress },
                ))
                gateway = StringArray(
                    linkProperties.routes
                        .filter { it.destination.prefixLength == 0 }
                        .mapNotNull { it.gateway }
                        .filterNot { it.isAnyLocalAddress }
                        .mapNotNull { it.hostAddress },
                )
                addresses = StringArray(
                    javaInterface.interfaceAddresses.map { addr ->
                        val host = if (addr.address is Inet6Address) {
                            Inet6Address.getByAddress(addr.address.address).hostAddress
                        } else {
                            addr.address.hostAddress
                        }
                        "$host/${addr.networkPrefixLength}"
                    },
                )
                var dumpFlags = 0
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    dumpFlags = OsConstants.IFF_UP or OsConstants.IFF_RUNNING
                }
                if (javaInterface.isLoopback) dumpFlags = dumpFlags or OsConstants.IFF_LOOPBACK
                if (javaInterface.isPointToPoint) {
                    dumpFlags = dumpFlags or OsConstants.IFF_POINTOPOINT
                }
                if (runCatching { javaInterface.supportsMulticast() }.getOrDefault(false)) {
                    dumpFlags = dumpFlags or OsConstants.IFF_MULTICAST
                }
                flags = dumpFlags
                metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            }
        }
        return InterfaceArray(result.iterator())
    }

    override fun underNetworkExtension(): Boolean = false

    override fun includeAllNetworks(): Boolean = false

    override fun readWIFIState(): WIFIState = WIFIState("", "")

    override fun clearDNSCache() {}

    override fun sendNotification(notification: Notification) {
        Log.i(TAG, "kernel notification: ${notification.title} ${notification.body}")
    }

    override fun cancelNotification(identifier: String, typeID: Int) {}

    override fun startNeighborMonitor(listener: NeighborUpdateListener?) {}

    override fun closeNeighborMonitor(listener: NeighborUpdateListener?) {}

    override fun registerMyInterface(name: String?) {}

    override fun localDNSTransport(): LocalDNSTransport = LocalDnsTransport(context())

    // 以下为 Tailscale / SSH 等高级功能，MVP 不支持（与 DigaBox 一致）
    override fun usePlatformShell(): Boolean = false
    override fun checkPlatformShell() = error("not supported")
    override fun openShellSession(
        user: PlatformUser?,
        command: String?,
        environ: StringIterator?,
        term: String?,
        rows: Int,
        cols: Int,
    ): ShellSession = error("not supported")

    override fun lookupUser(username: String?): PlatformUser = error("not supported")
    override fun lookupSFTPServer(): String = error("not supported")
    override fun readSystemSSHHostKey(): String = error("not supported")
    override fun tailscaleHostname(): String = Build.MODEL ?: "android"
    override fun usePlatformBridge(): Boolean = false
    override fun createBridge(options: BridgeOptions?): BridgeSession = error("not supported")

    // ---------------------------------------- CommandServerHandler 实现

    override fun serviceStop() {
        stop()
        ServiceState.setStatus(ConnectionStatus.STOPPED)
        ServiceState.setSystemStatus(ConnectionStatus.STOPPED)
    }

    override fun serviceReload() {}

    override fun getSystemProxyStatus(): SystemProxyStatus? = null

    override fun setSystemProxyEnabled(isEnabled: Boolean) {}

    override fun triggerNativeCrash() {}

    override fun writeDebugMessage(message: String?) {
        Log.d(TAG, message ?: "")
    }

    override fun connectSSHAgent(): Int = error("not supported")

    // ------------------------------------------------------------ 迭代器适配

    private class StringArray(
        private val values: List<String>,
    ) : StringIterator {
        private var index = 0
        override fun len(): Int = values.size
        override fun hasNext(): Boolean = index < values.size
        override fun next(): String = values[index++]
    }

    private class InterfaceArray(
        private val iterator: Iterator<LibboxNetworkInterface>,
    ) : NetworkInterfaceIterator {
        override fun hasNext(): Boolean = iterator.hasNext()
        override fun next(): LibboxNetworkInterface = iterator.next()
    }
}

/** 本地 DNS：通过安卓系统解析器查询，走非 VPN 的底层网络（与 DigaBox 一致）。 */
private class LocalDnsTransport(private val context: Context) : LocalDNSTransport {

    override fun raw(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    override fun exchange(context: ExchangeContext, message: ByteArray) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            context.errorCode(1)
            return
        }
        val connectivity = this.context.getSystemService(ConnectivityManager::class.java)
        val network = connectivity.allNetworks.firstOrNull { network ->
            connectivity.getNetworkCapabilities(network)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true
        }
        android.net.DnsResolver.getInstance().rawQuery(
            network,
            message,
            android.net.DnsResolver.FLAG_NO_RETRY,
            { command -> command.run() },
            null,
            object : android.net.DnsResolver.Callback<ByteArray> {
                override fun onAnswer(answer: ByteArray, rcode: Int) {
                    if (rcode == 0) context.rawSuccess(answer) else context.errorCode(rcode)
                }

                override fun onError(error: android.net.DnsResolver.DnsException) {
                    context.errorCode(error.code)
                }
            },
        )
    }

    override fun lookup(context: ExchangeContext, network: String, domain: String) {
        try {
            val addresses = java.net.InetAddress.getAllByName(domain)
                .mapNotNull { it.hostAddress }
            if (addresses.isEmpty()) {
                context.errorCode(3)
            } else {
                context.success(addresses.joinToString("\n"))
            }
        } catch (e: Exception) {
            context.errorCode(2)
        }
    }
}
