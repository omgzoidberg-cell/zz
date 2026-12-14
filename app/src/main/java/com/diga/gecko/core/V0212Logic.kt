package com.diga.gecko.core

/**
 * v0.2.12 纯逻辑：开关实心轨道（修泛白）+ 延迟自动测判定。
 *
 * 泛白根因：颜色值本身是深红/深绿（alpha=FF），但安卓自带 Switch
 * 轨道 drawable 是半透明的，setTrackTintList 只是给半透明轨道染色，
 * 叠在白底上就成了淡粉/淡绿。v0.2.12 改自绘实心轨道/圆钮
 * drawable（GradientDrawable 实心填充，见 MainActivity
 * solidSwitchTrack/solidSwitchThumb），不再对系统轨道染色。
 * 本文件给出颜色与几何的单一事实源，UI 与像素断言测试共用同一组
 * 数值，测试把轨道离屏渲染到白底/黑底后断言采样像素
 * alpha=255 且等于目标实心色（不再只查颜色数值）。
 */
object V0212Logic {

    // ------------------------------------------------ 开关种类

    /** 普通开关（设置等）：开启实心蓝（v0.2.28），正常尺寸。 */
    const val SWITCH_NORMAL = 0

    /** 代理开关：开启实心蓝（v0.2.28），放大（v0.2.11 尺寸保持）。 */
    const val SWITCH_PROXY = 1

    /** 链式代理开关（代理页内）：开启实心蓝（v0.2.28），正常尺寸。 */
    const val SWITCH_CHAIN = 2

    // ------------------------------------------------ 实心颜色

    /** 开启轨道实心色：全 App 统一蓝（v0.2.28）。alpha 恒 FF。 */
    fun switchOnColor(kind: Int, dark: Boolean): Int = when (kind) {
        SWITCH_PROXY, SWITCH_CHAIN -> V0211Logic.proxySwitchOnColor(dark)
        else -> V0211Logic.normalSwitchOnColor(dark)
    }

    /** 关闭轨道实心灰（深浅都与背景/开启色可辨）。 */
    fun switchOffColor(dark: Boolean): Int =
        V0211Logic.proxySwitchOffColor(dark)

    /** 圆钮实心色：白色（深色模式同样白钮，与实心轨道对比清楚）。 */
    fun switchThumbColor(dark: Boolean): Int = 0xFFFFFFFF.toInt()

    /** 圆钮描边色：浅灰/深灰细边，白钮在灰轨道上也可辨。 */
    fun switchThumbStrokeColor(dark: Boolean): Int =
        if (dark) 0xFF636366.toInt() else 0xFFD1D1D6.toInt()

    /** 圆钮投影色（半透明黑，只做投影层，不影响轨道实心）。 */
    fun switchThumbShadowColor(dark: Boolean): Int =
        if (dark) 0x66000000 else 0x33000000

    // ------------------------------------------------ 几何（dp）

    /** 轨道宽（dp）：与系统 Switch 接近，代理开关再整体放大。 */
    const val TRACK_WIDTH_DP = 52

    /** 轨道高（dp），圆角半径 = 高/2（胶囊形）。 */
    const val TRACK_HEIGHT_DP = 32

    /** 圆钮直径（dp），轨道内留 2dp 边。 */
    const val THUMB_DIAMETER_DP = 28

    /** 圆钮描边宽（dp）。 */
    const val THUMB_STROKE_DP = 1

    /** 轨道圆角半径（dp）。 */
    fun trackCornerRadiusDp(): Float = TRACK_HEIGHT_DP / 2f

    /** 代理开关放大倍数（沿用 v0.2.11，不回归尺寸）。 */
    fun switchScale(kind: Int): Float =
        if (kind == SWITCH_PROXY) V0211Logic.PROXY_SWITCH_SCALE else 1f

    /**
     * 轨道采样点（轨道坐标系，单位 dp）：开启时圆钮在右端，采左端
     * 中心；关闭时圆钮在左端，采右端中心。采样点避开圆钮与圆角，
     * 落在轨道实心填充区，像素断言用它取色。
     */
    fun trackSamplePointDp(checked: Boolean): Pair<Float, Float> {
        val x = if (checked) TRACK_HEIGHT_DP / 2f
        else TRACK_WIDTH_DP - TRACK_HEIGHT_DP / 2f
        return x to TRACK_HEIGHT_DP / 2f
    }

    /**
     * 标准 alpha 合成（src over dst），返回合成后 ARGB。
     * 实心色（alpha=FF）合成到任何底色都等于自身——像素断言正是
     * 用它证明轨道不再半透明泛白；旧染色轨道 alpha<255 时合成到
     * 白底会明显变浅（淡粉/淡绿），断言会失败。
     */
    fun blendOver(src: Int, dst: Int): Int {
        val sa = (src ushr 24) and 0xFF
        if (sa == 0xFF) return src
        if (sa == 0) return dst
        val da = (dst ushr 24) and 0xFF
        fun ch(shift: Int): Int {
            val s = (src ushr shift) and 0xFF
            val d = (dst ushr shift) and 0xFF
            return (s * sa + d * (255 - sa)) / 255
        }
        val outA = sa + da * (255 - sa) / 255
        return (outA shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    // ------------------------------------------------ 延迟自动测

    /** 自动测速最小间隔（ms）：进代理页频繁重建不重复测，防耗电。 */
    const val AUTO_LATENCY_MIN_INTERVAL_MS = 30_000L

    /**
     * 本侧当前测速签名：开关/节点选择/模式/链式任一变化签名都变，
     * 自动测速据此判断「配置变了要重测」；签名不变且刚测过不重测。
     */
    fun latencySignature(
        enabled: Boolean,
        selectedId: String?,
        domesticId: String?,
        foreignId: String?,
        routeMode: String,
        chainEnabled: Boolean,
    ): String = listOf(
        enabled.toString(), selectedId ?: "", domesticId ?: "",
        foreignId ?: "", routeMode, chainEnabled.toString(),
    ).joinToString("|")

    /**
     * 是否该自动测本侧延迟。没开不测（显示 --），正在测不重复测。
     * force=true 是内核重建就绪后（开关打开/节点/模式/链式变化都
     * 走内核重建）：配置刚生效，立即测本侧，测的是新配置/整条链。
     * force=false 是进代理页时：从未测过或距上次超过最小间隔才测；
     * 签名刚变但内核还没就绪时不在这里抢测（等就绪回调 force 测），
     * 避免测到旧出站。没有后台周期轮询，只这两个触发点。
     */
    fun shouldAutoMeasure(
        enabled: Boolean,
        busy: Boolean,
        signature: String,
        lastSignature: String?,
        lastMeasuredAtMs: Long,
        nowMs: Long,
        force: Boolean,
    ): Boolean {
        if (!enabled || busy) return false
        if (force) return true
        if (lastSignature == null || lastMeasuredAtMs <= 0L) return true
        if (signature != lastSignature) return false
        return nowMs - lastMeasuredAtMs >= AUTO_LATENCY_MIN_INTERVAL_MS
    }
}
