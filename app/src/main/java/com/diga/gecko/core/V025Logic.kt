package com.diga.gecko.core

import kotlin.math.abs

/**
 * v0.2.5 纯逻辑：所有开关统一深蓝、文字百分比缩放、连接悬浮键
 * 一直显示（已连接/未连接）、下载长按菜单动作。
 *
 * 开关颜色：v0.2.4 只代理开关加深（005FCC/0066E0），设置里的深色
 * 模式/广告拦截等普通开关仍是强调蓝 007AFF/0A84FF，真机截图上
 * 浅蓝发白、开没开看不清。v0.2.5 所有开关开启色统一深蓝，
 * 关闭轨道用可辨的灰（不再用近白的分隔线色）。
 *
 * 下载长按为何用户没找到：v0.2.2 长按监听挂在 viaRow 返回标题的
 * parent 上，那是行内文字容器（texts），不是整行——箭头/右侧空白
 * 区域长按无反应，且没有任何可见入口提示。v0.2.5 长按挂整行+
 * 所有子 View，并加可见的「⋯」菜单按钮。
 */
object V025Logic {

    /** 所有开关开启颜色（v0.2.28 起统一实心蓝，见 V0228Logic）。 */
    fun switchOnColor(dark: Boolean): Int =
        V0228Logic.blueSwitchOnColor(dark)

    /** 开关关闭轨道灰：浅色中灰、深色深灰，与背景/开启蓝都可辨。 */
    fun switchOffColor(dark: Boolean): Int =
        if (dark) 0xFF48484A.toInt() else 0xFFC7C7CC.toInt()

    /** 文字大小百分比档位（设置里单选，100 为默认）。 */
    val TEXT_ZOOM_OPTIONS = listOf(80, 90, 100, 110, 120, 150)

    /** 任意存量值吸附到最近档位（老数据/异常值兜底）。 */
    fun normalizeTextZoom(percent: Int): Int =
        TEXT_ZOOM_OPTIONS.minByOrNull { abs(it - percent) } ?: 100

    /** Gecko fontSizeFactor：百分比换算（120 -> 1.2）。 */
    fun fontSizeFactor(percent: Int): Float =
        normalizeTextZoom(percent) / 100f

    fun textZoomLabel(percent: Int): String = "${normalizeTextZoom(percent)}%"

    /** 连接悬浮键文案：一直显示，连上「已连接」、没连「未连接」。 */
    fun connectionFabText(connected: Boolean): String =
        if (connected) "已连接" else "未连接"

    /** 连接悬浮键底色：已连接蓝（同开关蓝）、未连接灰（白字都可读）。 */
    fun connectionFabColor(connected: Boolean): Int =
        if (connected) V0228Logic.blueSwitchOnColor(false)
        else 0xFF636366.toInt()

    /** 三个汉字小长方形尺寸（dp），比 vpn 三字母的 52 更宽。 */
    const val CONNECTION_FAB_WIDTH_DP = 64
    const val CONNECTION_FAB_HEIGHT_DP = 30
    const val CONNECTION_FAB_CORNER_DP = 8

    /**
     * 下载长按/「⋯」菜单动作：进行中取消+删除，已完成打开+删除，
     * 失败/已取消只删除。顺序即菜单顺序。
     */
    fun downloadMenuActions(status: String, hasLocalUri: Boolean): List<String> =
        when {
            status == "RUNNING" -> listOf("取消下载", "删除")
            status == "DONE" && hasLocalUri -> listOf("打开", "删除")
            else -> listOf("删除")
        }
}
