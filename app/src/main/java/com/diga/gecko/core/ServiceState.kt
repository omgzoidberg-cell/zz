package com.diga.gecko.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ConnectionStatus {
    STOPPED, STARTING, STARTED, STOPPING,
}

/**
 * UI / ViewModel / VpnService 之间的状态桥（同一进程内，直接用 StateFlow）。
 * v0.4.0 双开关：status/error 为浏览器侧（兼容旧调用），
 * systemStatus/systemError 为系统侧；vpnServiceReady 表示 BoxVpnService
 * 已注册可建 TUN；revokeCounter 在系统 VPN 被其他 VPN 顶掉/服务被杀时递增，
 * UI 据此把系统开关回落并按剩余开关重建内核。
 */
object ServiceState {
    private val _status = MutableStateFlow(ConnectionStatus.STOPPED)
    val status: StateFlow<ConnectionStatus> = _status

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _systemStatus = MutableStateFlow(ConnectionStatus.STOPPED)
    val systemStatus: StateFlow<ConnectionStatus> = _systemStatus

    private val _systemError = MutableStateFlow<String?>(null)
    val systemError: StateFlow<String?> = _systemError

    private val _vpnServiceReady = MutableStateFlow(false)
    val vpnServiceReady: StateFlow<Boolean> = _vpnServiceReady

    private val _revokeCounter = MutableStateFlow(0)
    val revokeCounter: StateFlow<Int> = _revokeCounter

    /** 浏览器开关镜像（ProxyManager 同步）：VPN 被顶掉时服务内
     *  据此决定重建仅浏览器配置还是停内核，不等 UI 回前台。 */
    @Volatile
    var browserEnabled: Boolean = false
        private set

    fun setBrowserEnabled(enabled: Boolean) {
        browserEnabled = enabled
    }

    fun setStatus(status: ConnectionStatus) {
        _status.value = status
    }

    fun setError(message: String?) {
        _error.value = message
    }

    fun setSystemStatus(status: ConnectionStatus) {
        _systemStatus.value = status
    }

    fun setSystemError(message: String?) {
        _systemError.value = message
    }

    fun setVpnServiceReady(ready: Boolean) {
        _vpnServiceReady.value = ready
    }

    fun notifyRevoked() {
        _revokeCounter.value++
    }
}
