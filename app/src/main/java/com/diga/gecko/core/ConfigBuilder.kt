package com.diga.gecko.core

import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.RouteMode
import org.json.JSONArray
import org.json.JSONObject

/**
 * 组装 sing-box 配置。v0.4.0 双开关：单内核双入站——
 * 浏览器入站 browser-in（mixed，只绑 127.0.0.1 随机端口，WebView 经
 * ProxyController 接入，不占系统 VPN）与系统入站 tun-in（TUN，代理全手机，
 * 参数同 DigaBox 已验证：gvisor、strict_route 关；v0.2.30 起
 * TUN 地址双栈 IPv4+IPv6，修只有 IPv4 地址却加 ::/0 路由的 IPv6 黑洞）。
 * 两侧各选各的节点与路由模式（分流/全局/自动），路由与 DNS 规则按
 * inbound tag 区分，互不串扰。
 */
object ConfigBuilder {

    /** 一侧的连接参数：选中节点 + 路由模式 + 自动模式国内/国外节点。 */
    data class SideConfig(
        val node: NodeProfile? = null,
        val routeMode: RouteMode = RouteMode.SPLIT,
        val domesticNode: NodeProfile? = null,
        val foreignNode: NodeProfile? = null,
        /** 直连侧（火狐版代理关时浏览器入口仍常驻，走 direct 出站）。 */
        val direct: Boolean = false,
        /**
         * v0.2.11 链式代理（国内前置→国外落地），默认关。
         * 关时生成配置与 v0.2.25 一致；开时分流/自动模式国内
         * 流量只走国内节点一跳（不直连、不进链），国外流量经
         * 国内节点 detour 到国外节点出口；全局模式全部走链。
         * 私有/局域网地址任何模式都直连。
         */
        val chainEnabled: Boolean = false,
    )

    private class Side(
        val side: ProxySide,
        val config: SideConfig,
        ruleSetDir: String?,
    ) {
        val inboundTag: String = side.inboundTag
        val proxyTag: String = "${side.name.lowercase()}-proxy"
        val cnTag: String = "${side.name.lowercase()}-proxy-cn"
        val remoteDnsTag: String = V0218Logic.remoteDnsTag(side)
        val remoteBackupDnsTag: String = V0218Logic.remoteBackupDnsTag(side)
        // 链式分流/自动时国内域名解析走国内节点一跳的 DNS tag
        // （detour 指向 cnTag，与国内流量出站一致，不直连解析）
        val cnDnsTag: String = "remote-${side.name.lowercase()}-cn"
        val cnBackupDnsTag: String = "remote-${side.name.lowercase()}-cn-backup"
        // 自动模式：国内流量走国内节点，国外流量走国外节点；
        // 没指定两个节点时退回分流（同旧版）
        val direct: Boolean = config.direct
        // 链式：校验不过直接抛错（fail closed，绝不生成回环/坏配置，
        // 调用方 applyCore 报错且内核保持停止，不泄漏直连）
        val chain: Boolean = !direct && config.chainEnabled
        init {
            if (chain) {
                val error = V0211Logic.chainError(
                    config.domesticNode, config.foreignNode,
                )
                require(error == null) { error ?: "链式代理配置无效" }
            }
            // v0.2.17：自动模式没选齐/选重直接抛错阻止连接，
            // 不再悄悄退化成全局走一个节点（fail closed）
            if (!direct && config.routeMode == RouteMode.AUTO) {
                val error = V0217Logic.autoModeError(
                    config.domesticNode, config.foreignNode,
                )
                require(error == null) { error ?: "自动模式配置无效" }
            }
        }
        val auto: Boolean = !direct && config.routeMode == RouteMode.AUTO &&
            ruleSetDir != null
        val split: Boolean = !direct &&
            (config.routeMode == RouteMode.SPLIT || auto) && ruleSetDir != null
        // 链式/自动的主出站都是国外节点（落地）；链式时它经国内节点 detour
        val mainNode: NodeProfile? =
            if (auto || chain) config.foreignNode else config.node
    }

    /** 旧版单开关入口（仅浏览器侧），保留给既有调用与测试。 */
    fun build(
        node: NodeProfile,
        logPath: String? = null,
        ruleSetDir: String? = null,
        routeMode: RouteMode = RouteMode.SPLIT,
        domesticNode: NodeProfile? = null,
        foreignNode: NodeProfile? = null,
        listenPort: Int = 2080,
        clashApiPort: Int? = null,
        clashSecret: String? = null,
    ): String = buildDual(
        browser = SideConfig(node, routeMode, domesticNode, foreignNode),
        system = null,
        logPath = logPath,
        ruleSetDir = ruleSetDir,
        listenPort = listenPort,
        clashApiPort = clashApiPort,
        clashSecret = clashSecret,
    )

    /**
     * 双开关配置：browser/system 任一为 null 表示该侧关闭（不生成对应入站）。
     * 两侧都 null 时不应调用（内核应停止）。
     */
    fun buildDual(
        browser: SideConfig?,
        system: SideConfig?,
        logPath: String? = null,
        ruleSetDir: String? = null,
        listenPort: Int = 2080,
        clashApiPort: Int? = null,
        clashSecret: String? = null,
    ): String {
        require(browser != null || system != null) { "两侧都关闭时不应生成配置" }
        val sides = listOfNotNull(
            browser?.let { Side(ProxySide.BROWSER, it, ruleSetDir) },
            system?.let { Side(ProxySide.SYSTEM, it, ruleSetDir) },
        )
        val anySplit = sides.any { it.split }

        val config = JSONObject().apply {
            put("log", JSONObject().apply {
                put("level", "warn")  // 省电：debug 日志持续写盘很耗电
                put("timestamp", true)
                if (logPath != null) put("output", logPath)
            })

            put("dns", JSONObject().apply {
                put("servers", JSONArray().apply {
                    // 远程 DNS 每侧主+备，都走该侧节点 detour（链式时
                    // detour 指向带 detour 的落地出站，整链解析不泄漏）：
                    // 主阿里 DoH（v0.4.7 选择），备腾讯 DoH（与阿里不同
                    // 服务商；不用 Cloudflare/Google 是因国内节点出口
                    // 经国内连不上，见 V0218Logic 注释）。
                    for (side in sides) {
                        if (side.direct) continue
                        put(dohServer(
                            side.remoteDnsTag,
                            V0218Logic.REMOTE_DOH_SERVER,
                            V0218Logic.REMOTE_DOH_NAME,
                            side.proxyTag,
                        ))
                        put(dohServer(
                            side.remoteBackupDnsTag,
                            V0218Logic.REMOTE_BACKUP_DOH_SERVER,
                            V0218Logic.REMOTE_BACKUP_DOH_NAME,
                            side.proxyTag,
                        ))
                        // 链式 + 分流/自动：国内域名解析与国内流量
                        // 一致，只走国内节点一跳（detour=cnTag，
                        // 不进链、不直连）；国外/谷歌解析仍走上面
                        // detour=proxyTag 的远程 DNS（整链）。
                        if (side.chain && side.split) {
                            put(dohServer(
                                side.cnDnsTag,
                                V0218Logic.REMOTE_DOH_SERVER,
                                V0218Logic.REMOTE_DOH_NAME,
                                side.cnTag,
                            ))
                            put(dohServer(
                                side.cnBackupDnsTag,
                                V0218Logic.REMOTE_BACKUP_DOH_SERVER,
                                V0218Logic.REMOTE_BACKUP_DOH_NAME,
                                side.cnTag,
                            ))
                        }
                    }
                    // 本地 DNS 主+备直连加密 DoH（v0.2.18 从明文 UDP
                    // 改加密）：解析节点域名（default_domain_resolver）
                    // 与分流的国内域名，不明文泄漏。不用 type=local：
                    // 系统解析通道在部分机型上无回音。不写 detour：
                    // 默认直连，写 detour=direct 内核会报
                    // "detour to an empty direct outbound makes no sense"
                    put(dohServer(
                        V0218Logic.LOCAL_DNS_TAG,
                        V0218Logic.LOCAL_DOH_SERVER,
                        V0218Logic.LOCAL_DOH_NAME,
                        null,
                    ))
                    put(dohServer(
                        V0218Logic.LOCAL_BACKUP_DNS_TAG,
                        V0218Logic.LOCAL_BACKUP_DOH_SERVER,
                        V0218Logic.LOCAL_BACKUP_DOH_NAME,
                        null,
                    ))
                })
                // DNS 规则按入口区分。主备切换用 sing-box 1.14 的
                // evaluate/respond 真机制（无原生 server failover，
                // 见 V0218Logic.dnsUseBackup）：先 evaluate 主，
                // NOERROR/NXDOMAIN 直接 respond，其余（传输错误/
                // SERVFAIL 等）落到 route 备用；主备都失败查询
                // 失败，绝不回落明文或直连解析（fail closed）。
                val dnsRules = JSONArray()
                for (side in sides) {
                    if (side.direct) {
                        // 直连侧：本地主备（加密），不走任何节点
                        addDnsFallbackRules(
                            dnsRules, side.inboundTag,
                            primaryTag = V0218Logic.LOCAL_DNS_TAG,
                            backupTag = V0218Logic.LOCAL_BACKUP_DNS_TAG,
                            evalTag = "eval-local-direct",
                        ) {}
                        continue
                    }
                    if (side.split) {
                        // 谷歌商店/服务域名强制远程解析，不被国内规则截走
                        // （v0.2.21 补商店下载链路，见 V0221Logic；
                        // 本组 DNS 规则排在国内本地解析之前）
                        addDnsFallbackRules(
                            dnsRules, side.inboundTag,
                            primaryTag = side.remoteDnsTag,
                            backupTag = side.remoteBackupDnsTag,
                            evalTag = "eval-google-${side.side.name.lowercase()}",
                        ) {
                            put(
                                "domain_suffix",
                                JSONArray(V0221Logic.GOOGLE_PLAY_FORCE_SUFFIXES),
                            )
                        }
                        // 国内域名解析：链式时走国内节点一跳的
                        // DNS（与国内流量出站一致）；非链式沿用
                        // 本地加密解析（主备），不进节点。
                        // 谷歌规则在上方，排在本规则之前。
                        addDnsFallbackRules(
                            dnsRules, side.inboundTag,
                            primaryTag = if (side.chain) side.cnDnsTag
                                else V0218Logic.LOCAL_DNS_TAG,
                            backupTag = if (side.chain) side.cnBackupDnsTag
                                else V0218Logic.LOCAL_BACKUP_DNS_TAG,
                            evalTag = "eval-cn-${side.side.name.lowercase()}",
                        ) {
                            put("rule_set", "geosite-cn")
                        }
                    }
                    // 该入口其余 DNS 走该侧远程主备（final 只能一个，
                    // 靠入口规则兜底）
                    addDnsFallbackRules(
                        dnsRules, side.inboundTag,
                        primaryTag = side.remoteDnsTag,
                        backupTag = side.remoteBackupDnsTag,
                        evalTag = "eval-remote-${side.side.name.lowercase()}",
                    ) {}
                }
                put("rules", dnsRules)
                put("final", sides.firstOrNull { !it.direct }?.remoteDnsTag ?: "local")
                put("strategy", "ipv4_only")
            })

            put("inbounds", JSONArray().apply {
                for (side in sides) {
                    when (side.side) {
                        ProxySide.BROWSER -> put(JSONObject().apply {
                            put("type", "mixed")
                            put("tag", side.inboundTag)
                            // 只绑回环 + 固定随机高端口，无账密
                            // （v0.2.20 去掉 v0.2.17 本机端口加锁：
                            // 真机 407 弹窗漏给用户且连不上网，
                            // 迪迦要求去掉，恢复无认证 SOCKS 入站）
                            put("listen", "127.0.0.1")
                            put("listen_port", listenPort)
                        })
                        ProxySide.SYSTEM -> put(JSONObject().apply {
                            // 同 DigaBox 已验证参数：gvisor、
                            // strict_route 关、系统默认路由 + protect()。
                            // v0.2.30 TUN 地址双栈（sing-box 官方示例）：
                            // 旧版只有 IPv4 地址，Builder 却加 ::/0
                            // 路由，IPv6 流量进 TUN 无地址承接成黑洞；
                            // 加 IPv6 ULA 地址后 Builder 的 inet6
                            // 地址/路由处理（BoxVpnService 已有）生效。
                            put("type", "tun")
                            put("tag", side.inboundTag)
                            put(
                                "address",
                                JSONArray(
                                    listOf(
                                        "172.19.0.1/30",
                                        "fdfe:dcba:9876::1/126",
                                    ),
                                ),
                            )
                            put("mtu", 9000)
                            put("auto_route", true)
                            put("strict_route", false)
                            put("stack", "gvisor")
                            put("endpoint_independent_nat", true)
                        })
                    }
                }
            })


            // WireGuard 在 sing-box 1.11+ 是 endpoint 不是 outbound：
            // 节点 JSON 同样存 outboundJson，组装时按协议分开放，
            // 路由规则按 tag 引用 endpoint 与 outbound 一致
            val endpointEntries = mutableListOf<JSONObject>()
            put("outbounds", JSONArray().apply {
                for (side in sides) {
                    if (side.direct) continue
                    val main = JSONObject(side.mainNode!!.outboundJson).apply {
                        put("tag", side.proxyTag)
                        // 链式：国外节点（落地）的拨号经国内节点（前置）
                        // detour，出口为国外节点；远程 DNS detour 本就指向
                        // proxyTag，因此 DNS 跟落地走整条链，不泄漏。
                        // WireGuard endpoint 同样支持 detour（无 listen_port 时）。
                        if (side.chain) put("detour", side.cnTag)
                    }
                    if (side.mainNode!!.protocol ==
                        com.diga.gecko.data.Protocol.WIREGUARD
                    ) {
                        endpointEntries += main
                    } else {
                        put(main)
                    }
                    if (side.auto || side.chain) {
                        val cn = JSONObject(
                            side.config.domesticNode!!.outboundJson,
                        ).apply { put("tag", side.cnTag) }
                        if (side.config.domesticNode.protocol ==
                            com.diga.gecko.data.Protocol.WIREGUARD
                        ) {
                            endpointEntries += cn
                        } else {
                            put(cn)
                        }
                    }
                }
                put(JSONObject().apply {
                    put("type", "direct")
                    put("tag", "direct")
                })
            })
            if (endpointEntries.isNotEmpty()) {
                put("endpoints", JSONArray().apply {
                    endpointEntries.forEach { put(it) }
                })
            }

            put("route", JSONObject().apply {
                put("rules", JSONArray().apply {
                    for (side in sides) {
                        // TUN 的 DNS 查询劫持进内核 DNS（仅系统侧，浏览器侧
                        // SOCKS 域名由内核内部解析，不需要劫持）
                        if (side.side == ProxySide.SYSTEM) {
                            put(JSONObject().apply {
                                put("inbound", side.inboundTag)
                                put("port", 53)
                                put("action", "hijack-dns")
                            })
                        }
                        // 浏览器侧不加 sniff（v0.4.8 已证明有害）：SOCKS
                        // 域名本就原样进 outbound，嗅探只增握手延迟/
                        // 取消风险。系统侧 sniff 在下方私有直连之后。
                        // v0.4.4：拦截入站 UDP 443（HTTP/3/QUIC），逼网页回退
                        // TCP。内部 SOCKS 路径 UDP 不通时 Meta 系站点脚本卡死
                        // 黑屏（muse.ai 实测），TUN 侧同样拦截保持一致。
                        // 只按 inbound 限定入站流量：Hy2/WireGuard 节点自身
                        // UDP 出站不受影响，DNS 53 也不受影响。
                        if (!side.direct) put(JSONObject().apply {
                            put("inbound", side.inboundTag)
                            put("network", "udp")
                            put("port", 443)
                            put("action", "reject")
                        })
                        // 局域网 / 私有地址直连（在 sniff 之前：私有
                        // 判定只看 IP 不需要域名，先直连免嗅探延迟，
                        // 且局域网不被后面的域名规则截走）
                        put(JSONObject().apply {
                            put("inbound", side.inboundTag)
                            put("ip_is_private", true)
                            put("outbound", "direct")
                        })
                        // v0.2.18 系统侧分流嗅探：TUN 流量只有 IP，
                        // 不嗅域名 geosite-cn 永远匹配不上、分流只靠
                        // geoip。位置在 hijack-dns/UDP443 拦截/私有
                        // 直连之后、分流规则之前。1.14 的 sniff 动作
                        // 无 override_destination 字段（那是旧入站
                        // sniff_override_destination）：嗅探只把域名
                        // 记进 metadata 供域名规则匹配，destination
                        // 保留原 IP——geoip/ip_is_private 仍按 IP 判，
                        // 直连/节点拨号仍连原 IP 不重新解析，不改变
                        // 目标地址、不引入解析泄漏。只嗅 tls/http
                        // （见 V0218Logic.SYSTEM_SNIFFERS）。
                        if (side.side == ProxySide.SYSTEM && !side.direct) {
                            put(JSONObject().apply {
                                put("inbound", side.inboundTag)
                                put("action", "sniff")
                                put(
                                    "sniffer",
                                    JSONArray(V0218Logic.SYSTEM_SNIFFERS),
                                )
                                put("timeout", V0218Logic.SYSTEM_SNIFF_TIMEOUT)
                            })
                        }
                        if (side.split) {
                            // 系统侧：谷歌商店/服务强制走系统侧节点，避免下载服务器
                            // 国内缓存 IP 被分流误判直连（同 DigaBox v0.1.18 修复）。
                            // 浏览器侧自身包名不适用（流量已在 browser-in 内）。
                            if (side.side == ProxySide.SYSTEM) {
                                put(JSONObject().apply {
                                    put("inbound", side.inboundTag)
                                    put(
                                        "package_name",
                                        JSONArray(
                                            listOf(
                                                "com.android.vending",
                                                "com.google.android.gms",
                                            ),
                                        ),
                                    )
                                    put("outbound", side.proxyTag)
                                })
                            }
                            // 谷歌系域名强制走本侧节点（自动模式即国外
                            // 节点）：商店下载/视频域名不被 geosite-cn/
                            // geoip-cn 误判国内截走（同 DigaBox v0.1.18
                            // 修复，v0.2.21 补商店下载链路；本规则排在下方
                            // geosite-cn/geoip-cn 国内规则之前，系统侧另有
                            // 上面的包名规则双保险）
                            put(JSONObject().apply {
                                put("inbound", side.inboundTag)
                                put(
                                    "domain_suffix",
                                    JSONArray(V0221Logic.GOOGLE_PLAY_FORCE_SUFFIXES),
                                )
                                put("outbound", side.proxyTag)
                            })
                            // 国内规则出站：自动（非链式）走国内节点
                            // （原有行为）；链式开时分流/自动都只走
                            // 国内节点一跳（不再直连、不进链）；
                            // 非链式分流直连（v0.2.25 行为不变）。
                            // 谷歌规则在上方，排在本规则之前；私有
                            // 地址直连规则更靠前；其余（国外）落到
                            // 下方兜底走 proxyTag（链式即整链）。
                            put(JSONObject().apply {
                                put("inbound", side.inboundTag)
                                put(
                                    "rule_set",
                                    JSONArray(listOf("geosite-cn", "geoip-cn")),
                                )
                                put(
                                    "outbound",
                                    if (side.auto || side.chain) side.cnTag
                                    else "direct",
                                )
                            })
                        }
                        // 该入口其余流量走该侧节点（final 只能一个，靠入口规则兜底）
                        put(JSONObject().apply {
                            put("inbound", side.inboundTag)
                            put("outbound", if (side.direct) "direct" else side.proxyTag)
                        })
                    }
                })
                if (anySplit) {
                    put("rule_set", JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", "local")
                            put("tag", "geosite-cn")
                            put("format", "binary")
                            put("path", "$ruleSetDir/geosite-cn.srs")
                        })
                        put(JSONObject().apply {
                            put("type", "local")
                            put("tag", "geoip-cn")
                            put("format", "binary")
                            put("path", "$ruleSetDir/geoip-cn.srs")
                        })
                    })
                }
                put("final", if (sides.first().direct) "direct" else sides.first().proxyTag)
                // v0.2.29 防回环开关：有系统侧（TUN）时必须 true，
                // 内核才把 protect() 的 ProtectFunc 挂到所有出站
                // 拨号（DefaultDialer TCP/UDP/listener，覆盖节点、
                // direct 与 DNS DoH 的最终拨号）；false 时 protect
                // 根本不会被调用，旧版靠按包名排除自身防回环，
                // 但那会让 vivo 多开同包名分身没网。仅浏览器侧
                // 无 TUN 保持 false，拨号行为与旧版一致。
                put(
                    "auto_detect_interface",
                    sides.any { it.side == ProxySide.SYSTEM },
                )
                put("default_domain_resolver", "local")
            })

            put("experimental", JSONObject().apply {
                put("cache_file", JSONObject().apply {
                    put("enabled", true)
                })
                // clash_api 端口随机只绑回环 + secret 认证
                // （v0.2.17：无 secret 时本机其他 App 能看连接列表）
                if (clashApiPort != null) {
                    put("clash_api", JSONObject().apply {
                        put("external_controller", "127.0.0.1:$clashApiPort")
                        if (!clashSecret.isNullOrBlank()) {
                            put("secret", clashSecret)
                        }
                    })
                }
            })
        }
        return config.toString()
    }

    /** DoH DNS server 定义；detour 为 null 表示直连（不写字段）。 */
    private fun dohServer(
        tag: String,
        server: String,
        serverName: String,
        detour: String?,
    ): JSONObject = JSONObject().apply {
        put("type", "https")
        put("tag", tag)
        put("server", server)
        put("tls", JSONObject().apply {
            put("enabled", true)
            put("server_name", serverName)
        })
        if (detour != null) put("detour", detour)
    }

    /**
     * 一组 DNS 主备规则（evaluate 主 -> respond 权威应答 ->
     * route 备用），判定语义见 V0218Logic.dnsUseBackup。
     * [match] 填充除 inbound 外的匹配字段（域名/规则集等）。
     */
    private fun addDnsFallbackRules(
        rules: JSONArray,
        inboundTag: String,
        primaryTag: String,
        backupTag: String,
        evalTag: String,
        match: JSONObject.() -> Unit,
    ) {
        rules.put(JSONObject().apply {
            put("inbound", inboundTag)
            match()
            put("action", "evaluate")
            put("server", primaryTag)
            put("tag", evalTag)
            put("timeout", V0218Logic.DNS_PRIMARY_TIMEOUT)
        })
        for (rcode in listOf("NOERROR", "NXDOMAIN")) {
            rules.put(JSONObject().apply {
                put("inbound", inboundTag)
                put("match_response", evalTag)
                put("response_rcode", rcode)
                put("action", "respond")
            })
        }
        rules.put(JSONObject().apply {
            put("inbound", inboundTag)
            match()
            put("server", backupTag)
        })
    }
}
