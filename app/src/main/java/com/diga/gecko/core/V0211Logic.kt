package com.diga.gecko.core

import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.Protocol

/**
 * v0.2.11 纯逻辑：代理页底部三开关改版 + 链式代理（国内前置/国外落地）。
 *
 * 底部改版：系统/浏览器/订阅三列，每列开关在名字正上方、同时可见可
 * 直接开关，点名字切页。页脚固定高度显式布局（v0.2.8 塌陷教训：
 * 不靠 wrap_content 撑高，内容区 weight=1 不被顶出屏幕）。
 * 三个代理开关放大一号、开启红色；设置里普通开关保持绿色不变。
 * 系统/浏览器开关旁各显示本侧延迟（generate_204 经本侧出站实测，
 * 双开不同节点靠 Clash API 按出站 tag 分离，不测串）；订阅无延迟。
 *
 * 链式代理（方案一）：每侧独立开关，默认关。关时生成配置与旧版
 * 一致；开时走国外的流量 手机→国内节点（前置）→国外节点（落地）
 * →网站，出口为国外节点。分流模式国内流量直连、自动模式国内
 * 流量走国内节点，都不进链；全局模式全部流量走链（全局定义）。
 */
object V0211Logic {

    // ------------------------------------------------ 底部三开关布局

    /** 页脚三列总高度（dp）：开关+延迟行 + 名字行，固定高度。 */
    const val PROXY_FOOTER_COLUMNS_DP = 88

    /** 页脚灰条高度（dp，同 v0.2.9）。 */
    const val PROXY_FOOTER_BAR_DP = 8

    /** 页脚总高度（dp）= 灰条 + 三列区。 */
    fun proxyFooterHeightDp(): Int = PROXY_FOOTER_BAR_DP + PROXY_FOOTER_COLUMNS_DP

    /** 底部三列标题，顺序固定：系统 / 浏览器 / 订阅。 */
    val PROXY_COLUMN_TITLES = listOf("系统", "浏览器", "订阅")

    /** 代理开关放大倍数（相对系统默认 Switch 尺寸）。 */
    const val PROXY_SWITCH_SCALE = 1.3f

    /** 代理开关开启颜色（红色，v0.2.11 用户要求；只代理页三开关）。 */
    fun proxySwitchOnColor(dark: Boolean): Int =
        if (dark) 0xFFFF453A.toInt() else 0xFFD70015.toInt()

    /** 代理开关关闭轨道灰（同普通开关，可辨）。 */
    fun proxySwitchOffColor(dark: Boolean): Int =
        V026Logic.switchOffColor(dark)

    /** 普通（设置）开关开启仍绿色，不受代理开关改红影响。 */
    fun normalSwitchOnColor(dark: Boolean): Int =
        V026Logic.switchOnColor(dark)

    /**
     * 本侧延迟文案：没开显示 --（不测）；测中 …；测通 Nms；
     * 测不通（ms=null 且非测中）--。
     */
    fun latencyText(enabled: Boolean, busy: Boolean, ms: Long?): String = when {
        !enabled -> "--"
        busy -> "…"
        ms != null -> "${ms}ms"
        else -> "--"
    }

    /** 本侧出站 tag（与 ConfigBuilder 的 proxyTag 一致）。 */
    fun outboundTag(side: ProxySide): String =
        "${side.name.lowercase()}-proxy"

    /** 延迟测试地址（用户指定，generate_204）。 */
    const val LATENCY_URL = "https://www.google.com/generate_204"

    /**
     * Clash API 按出站测延迟路径：GET /proxies/{tag}/delay。
     * 内核以该出站为 dialer 对 LATENCY_URL 做 HEAD 计时，链式时
     * 出站带 detour，测的就是整条链；双开时两 tag 不同，不测串。
     */
    fun clashDelayPath(side: ProxySide, timeoutMs: Int = 5000): String =
        "/proxies/${outboundTag(side)}/delay" +
            "?url=${java.net.URLEncoder.encode(LATENCY_URL, "UTF-8")}" +
            "&timeout=$timeoutMs"

    // ------------------------------------------------ 链式代理校验

    /**
     * 协议组合是否允许串链。落地（国外）是 TCP 类（VLESS/VMess）时，
     * 前置只需能拨 TCP，四种前置都行。落地是 UDP 类（Hy2/WireGuard）
     * 时，前置必须能转发 UDP：Hy2/WireGuard 前置可以；VLESS/VMess
     * 前置的 UDP 转发依赖服务端支持（WS 节点常见不支持），语义不可靠，
     * 直接阻止并提示换组合，不静默生成可能不通的配置。
     */
    fun chainProtocolAllowed(domestic: Protocol, foreign: Protocol): Boolean =
        when (foreign) {
            Protocol.VLESS, Protocol.VMESS -> true
            Protocol.HYSTERIA2, Protocol.WIREGUARD ->
                domestic == Protocol.HYSTERIA2 ||
                    domestic == Protocol.WIREGUARD
        }

    /**
     * 链式开启前校验，返回 null 表示可开，否则中文错误说明（指明缺
     * 哪个/为什么）。UI 开启时与 ConfigBuilder 生成时共用，fail closed：
     * 校验不过绝不生成回环/坏配置。
     */
    fun chainError(domestic: NodeProfile?, foreign: NodeProfile?): String? {
        if (domestic == null && foreign == null) {
            return "链式代理需要先选国内节点（前置）和国外节点（落地）"
        }
        if (domestic == null) return "链式代理还缺国内节点（前置），先在「国内」里选一个"
        if (foreign == null) return "链式代理还缺国外节点（落地），先在「国外」里选一个"
        if (domestic.id == foreign.id) {
            return "国内（前置）和国外（落地）不能是同一个节点"
        }
        if (!chainProtocolAllowed(domestic.protocol, foreign.protocol)) {
            return "落地是 ${foreign.protocol.label} 需要 UDP 前置，" +
                "${domestic.protocol.label} 前置串不了这条链；" +
                "请把国外节点换成 VLESS/VMess，或国内节点换成 Hy2/WireGuard"
        }
        return null
    }

    /** 链式行副标题：开时显示 前置名 → 落地名，关时显示用途说明。 */
    fun chainSubtitle(
        enabled: Boolean,
        domestic: NodeProfile?,
        foreign: NodeProfile?,
    ): String = if (enabled && domestic != null && foreign != null) {
        "${domestic.name} → ${foreign.name}"
    } else {
        "国内节点做前置，国外节点做落地"
    }
}
