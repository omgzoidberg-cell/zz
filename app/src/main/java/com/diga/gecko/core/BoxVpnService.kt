package com.diga.gecko.core

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.diga.gecko.data.NodeStore
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.TunOptions
import kotlin.concurrent.thread

/**
 * 系统代理 VPN 服务（v0.4.0 双开关的系统侧）：建 TUN 网卡把 fd 交给
 * CoreController 的单内核（tun-in 入站）。防回环靠内核出站
 * protect()（见 CoreController.autoDetectInterfaceControl 与
 * ConfigBuilder 的 auto_detect_interface），不按包名排除自身。
 * 内核启停由 UI/ViewModel 编排（双开关组合重建），本服务只负责
 * 前台保活通知、TUN 创建、被其他 VPN 顶掉时状态回落、
 * 进程被杀重启后按持久化选择恢复系统代理。
 * 实现移植自 DigaBox 已验证的 BoxVpnService（只读参考，未改 DigaBox）。
 */
class BoxVpnService : VpnService() {

    private var tunFd: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            when (intent?.action) {
                ACTION_STOP -> {
                    // UI 已按新开关组合重建/停止内核，这里只收尾服务本身
                    CoreController.unregisterVpnService(this)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                ACTION_START -> {
                    startForegroundWithNotification("系统代理连接中…")
                    CoreController.registerVpnService(this)
                }
                else -> {
                    // 进程被杀后系统重启服务（START_STICKY，intent 为 null）：
                    // 按持久化的系统开关与选择恢复（v0.2.18 浏览器
                    // 开关也已持久化，restoreSystemOnly 内一并恢复
                    // 浏览器侧选择）；没开过就自停不假装开启
                    startForegroundWithNotification("系统代理连接中…")
                    CoreController.registerVpnService(this)
                    thread(name = "vpn-restore") {
                        val restored = runCatching {
                            ServiceState.setSystemStatus(ConnectionStatus.STARTING)
                            CoreController.restoreSystemOnly(this)
                        }.onFailure { e ->
                            Log.e(TAG, "restore system proxy failed", e)
                            ServiceState.setSystemError("系统代理恢复失败：${e.message}")
                        }.getOrDefault(false)
                        if (restored) {
                            ServiceState.setSystemStatus(ConnectionStatus.STARTED)
                            val nodeName = runCatching {
                                val state = NodeStore(this).load()
                                state.nodes.firstOrNull {
                                    it.id == state.systemSelectedId
                                }?.name
                            }.getOrNull()
                            updateNotification(
                                if (nodeName.isNullOrBlank()) {
                                    "系统代理 · 已连接"
                                } else {
                                    "系统代理 $nodeName · 已连接"
                                },
                            )
                        } else {
                            ServiceState.setSystemStatus(ConnectionStatus.STOPPED)
                            CoreController.unregisterVpnService(this)
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "onStartCommand failed", e)
            ServiceState.setSystemError("系统代理启动失败：${e.message}")
            ServiceState.setSystemStatus(ConnectionStatus.STOPPED)
            CoreController.unregisterVpnService(this)
            stopSelf()
        }
        return START_STICKY
    }

    /**
     * 被其他 VPN 顶掉/授权撤销：系统开关正确回落（持久化意图清掉、
     * 状态 STOPPED、通知 UI 按剩余开关重建内核），不假装还开着。
     * 浏览器侧若开着，内核先不杀（mixed 入站仍可用），UI 收到
     * revokeCounter 后重建为仅浏览器配置；浏览器侧没开则直接停内核。
     */
    override fun onRevoke() {
        Log.i(TAG, "VPN revoked")
        runCatching {
            val store = NodeStore(this)
            val state = store.load()
            if (state.systemEnabled) store.save(state.copy(systemEnabled = false))
        }
        closeTun()
        CoreController.unregisterVpnService(this)
        ServiceState.setSystemStatus(ConnectionStatus.STOPPED)
        ServiceState.setSystemError("系统代理已被其他 VPN 顶掉")
        // v0.2.17：后台被顶掉也立即处理不等回前台——通知用户，
        // 浏览器侧开着就服务内重建仅浏览器配置（去掉死 TUN 入站），
        // 没开就停内核。其他 App 在新 VPN 下走对方/直连无法代管，
        // 明确提示不假装系统代理还开着。
        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "系统代理状态",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
            manager.notify(
                NOTIFICATION_ID + 1,
                NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentTitle("zz")
                    .setContentText("系统代理已被其他 VPN 顶掉，其他 App 不再走 zz 节点")
                    .setSmallIcon(android.R.drawable.stat_sys_warning)
                    .setAutoCancel(true)
                    .build(),
            )
        }
        thread(name = "vpn-revoke-rebuild") {
            runCatching {
                if (ServiceState.browserEnabled) {
                    val state = NodeStore(this).load()
                    val nodes = state.nodes
                    val node = nodes.firstOrNull {
                        it.id == state.selectedId
                    } ?: nodes.firstOrNull()
                    if (node != null) {
                        CoreController.start(
                            this,
                            browser = ConfigBuilder.SideConfig(
                                node = node,
                                routeMode = state.routeMode,
                                domesticNode = nodes.firstOrNull {
                                    it.id == state.domesticId
                                },
                                foreignNode = nodes.firstOrNull {
                                    it.id == state.foreignId
                                },
                                chainEnabled = state.browserChainEnabled,
                            ),
                            system = null,
                            fixedPort = getSharedPreferences(
                                "gecko", MODE_PRIVATE,
                            ).getInt("mixedPort", -1),
                        )
                        ServiceState.setStatus(ConnectionStatus.STARTED)
                    } else {
                        CoreController.stop()
                    }
                } else {
                    CoreController.stop()
                }
            }.onFailure { e ->
                Log.e(TAG, "revoke rebuild failed", e)
                ServiceState.setStatus(ConnectionStatus.STOPPED)
                ServiceState.setError("系统代理被顶掉后重建失败：${e.message}")
            }
        }
        ServiceState.notifyRevoked()
        super.onRevoke()
    }

    override fun onDestroy() {
        val wasTunActive = CoreController.tunActive
        CoreController.unregisterVpnService(this)
        closeTun()
        if (wasTunActive &&
            ServiceState.systemStatus.value == ConnectionStatus.STARTED
        ) {
            // 服务被系统杀掉但内核还在：系统侧回落并通知 UI 重建
            ServiceState.setSystemStatus(ConnectionStatus.STOPPED)
            ServiceState.notifyRevoked()
        }
        super.onDestroy()
    }

    // ------------------------------------------------------------ TUN

    /** 内核回调建 TUN（同 DigaBox 已验证实现，防回环靠 protect()）。 */
    fun openTunInternal(options: TunOptions): Int {
        if (prepare(this) != null) error("缺少 VPN 权限")

        val builder = Builder()
            .setSession("zz")
            .setMtu(options.getMTU())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val inet4 = options.inet4Address
        while (inet4.hasNext()) {
            val address = inet4.next()
            builder.addAddress(address.address(), address.prefix())
        }
        val inet6 = options.inet6Address
        while (inet6.hasNext()) {
            val address = inet6.next()
            builder.addAddress(address.address(), address.prefix())
        }

        if (options.autoRoute) {
            if (options.getDNSMode().value != Libbox.DNSModeDisabled) {
                val dnsServers = options.getDNSServerAddress()
                while (dnsServers.hasNext()) {
                    builder.addDnsServer(dnsServers.next())
                }
            }
            val inet4Routes = options.inet4RouteAddress
            if (inet4Routes.hasNext()) {
                while (inet4Routes.hasNext()) {
                    val route = inet4Routes.next()
                    builder.addRoute(route.address(), route.prefix())
                }
            } else {
                builder.addRoute("0.0.0.0", 0)
            }
            val inet6Routes = options.inet6RouteAddress
            if (inet6Routes.hasNext()) {
                while (inet6Routes.hasNext()) {
                    val route = inet6Routes.next()
                    builder.addRoute(route.address(), route.prefix())
                }
            } else {
                builder.addRoute("::", 0)
            }
        }

        // v0.2.29：不再按包名排除自身。vivo 多开分身与本体同
        // 包名（不同 user），按包名排除会波及分身、使其流量被
        // TUN 异常处理而没网（其他软件正常、关系统代理分身
        // 正常）。内核出站防回环改由 protect() 承担：系统侧
        // 配置 auto_detect_interface=true 时，内核所有出站
        // 拨号（TCP/UDP、direct、DNS DoH、节点/链式 detour
        // 的最终拨号）都经 DefaultDialer 的 Control 回调
        // autoDetectInterfaceControl -> VpnService.protect(fd)
        // 绕过 TUN；WireGuard 每接口拨号则绑定物理网卡。
        // 本体非内核流量（订阅拉取、更新检查等）系统代理开
        // 时进 TUN 走系统侧规则，不回环（内核出站已 protect）；
        // 浏览器侧仍走 mixed 入站 loopback，不受影响。
        val pfd = builder.establish() ?: error("VPN 网卡创建失败（权限被撤销？）")
        // v0.2.18 reload 路径旧实例关闭后新实例直接再建 TUN，
        // 中间没人 closeTun：新网卡建立后再关旧 pfd（内核对
        // fd 做了 dup，关 Java 侧原件不影响内核副本；先建后关
        // 避免 VPN 短暂消失被其他 App 钻空子直连）
        val old = tunFd
        tunFd = pfd
        if (old != null && old !== pfd) runCatching { old.close() }
        return pfd.fd
    }

    fun closeTun() {
        runCatching { tunFd?.close() }
        tunFd = null
    }

    // ------------------------------------------------------------ 通知

    private fun startForegroundWithNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "系统代理状态", NotificationManager.IMPORTANCE_LOW),
        )
        val notification = buildNotification(text)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // 前台服务类型不被系统接受时降级，绝不因通知闪退（同 DigaBox）
            Log.e(TAG, "startForeground with type failed, fallback", e)
            runCatching { startForeground(NOTIFICATION_ID, notification) }
        }
    }

    fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("zz")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent().setClassName(packageName, "com.diga.gecko.MainActivity"),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()

    companion object {
        private const val TAG = "BoxVpnService"
        private const val CHANNEL_ID = "vpn_status"
        private const val NOTIFICATION_ID = 2
        const val ACTION_START = "com.diga.gecko.START_VPN"
        const val ACTION_STOP = "com.diga.gecko.STOP_VPN"
    }
}
