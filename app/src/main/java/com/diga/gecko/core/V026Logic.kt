package com.diga.gecko.core

import kotlin.math.abs

/**
 * v0.2.6 纯逻辑：开关统一绿色、下拉刷新判定、主页正方形入口与
 * 搜索框下移居中、媒体服务降级判定。
 *
 * 视频点播放闪退嫌疑链：MediaSession.onPlay -> MediaPlaybackService
 * .start() 旧版无 try/catch 直接 startForegroundService，且服务内
 * plain startForeground(id, notification) 不带类型（targetSdk 36 /
 * Android 14+ 前台服务类型要求比 BoxVpnService 已做的 ServiceCompat
 * 带类型调用更严，vivo 等机型可抛 SecurityException /
 * ForegroundServiceStartNotAllowedException）。异常从 Gecko delegate
 * 冒泡即整 App 闪退。v0.2.6 媒体链全程 catch 降级：服务起不来只
 * 失去后台播放通知，视频前台继续播，日志留 [media] 定位行。
 */
object V026Logic {

    /** 所有开关开启颜色（绿色，v0.2.6 用户要求统一改绿）。 */
    fun switchOnColor(dark: Boolean): Int =
        if (dark) 0xFF30D158.toInt() else 0xFF1E9E4A.toInt()

    /** 开关关闭轨道灰（同 v0.2.5，与背景/开启绿都可辨）。 */
    fun switchOffColor(dark: Boolean): Int =
        if (dark) 0xFF48484A.toInt() else 0xFFC7C7CC.toInt()

    /** 下拉刷新触发距离（dp）：页面在顶部时下拉超过它松手刷新。 */
    const val PULL_REFRESH_TRIGGER_DP = 72

    /** 下拉刷新指示出现距离（dp）。 */
    const val PULL_REFRESH_SHOW_DP = 24

    /** 边缘手势区宽度（dp）：下拉刷新不抢左右边缘返回/前进。 */
    const val EDGE_GESTURE_ZONE_DP = 36

    /**
     * 下拉刷新判定：只在页面滚动到顶部（scrollY<=0）、单指竖直
     * 下拉占主导（dy > |dx| * 1.5）、起点不在边缘手势区、
     * 非主页/非全屏时成立。dy/dx 单位 px，thresholdPx 为触发距离。
     */
    fun pullRefreshShouldTrigger(
        dyPx: Float,
        dxPx: Float,
        scrollY: Int,
        thresholdPx: Float,
        startXPx: Float,
        viewWidthPx: Int,
        edgeZonePx: Float,
        home: Boolean,
        fullscreen: Boolean,
    ): Boolean {
        if (home || fullscreen) return false
        if (scrollY > 0) return false
        if (startXPx < edgeZonePx) return false
        if (viewWidthPx > 0 && startXPx > viewWidthPx - edgeZonePx) {
            return false
        }
        if (dyPx < thresholdPx) return false
        return dyPx > abs(dxPx) * 1.5f
    }

    /** 下拉指示文案：未达触发距离提示继续下拉，达到提示松开。 */
    fun pullRefreshHint(dyPx: Float, thresholdPx: Float): String =
        if (dyPx >= thresholdPx) "松开刷新" else "下拉刷新"

    /** 主页搜索框顶部留白（dp）：v0.2.6 下移居中（旧 64）。 */
    const val HOME_SEARCH_TOP_PADDING_DP = 120

    /** 主页正方形入口图标盒边长（dp，与快捷方式一致）。 */
    const val HOME_ENTRY_BOX_DP = 52

    /** 主页正方形入口：书签/代理，不再显示节点信息行。 */
    val HOME_SQUARE_ENTRIES = listOf("书签", "代理")

    /**
     * 媒体前台服务启动结果降级：服务启动/通知失败只关后台播放，
     * 不影响视频本身播放，更不能闪退。
     */
    fun mediaServiceDegraded(startOk: Boolean): Boolean = !startOk
}
