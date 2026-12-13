package com.diga.gecko.core

import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.RouteMode
import org.json.JSONArray
import org.json.JSONObject

/**
 * 组装 sing-box 配置。v0.4.0 双开关：单内核双入站——
 * 浏览器入站 browser-in（mixed，只绑 127.0.0.1 随机端口，WebView 经
 * ProxyController 接入，不占系统 VPN）与系统入站 tun-in（TUN，代理全手机，
 * 参数同 DigaBox 已验证：gvisor、纯 IPv4、strict_route 关）。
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
         * 关时生成配置与旧版一致；开时走国外的流量经国内节点
         * detour 到国外节点出口，国内流量按模式直连/走国内节点。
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
        val remoteDnsTag: String = "remote-${side.name.lowercase()}"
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
        proxyUsername: String? = null,
        proxyPassword: String? = null,
        clashSecret: String? = null,
    ): String = buildDual(
        browser = SideConfig(node, routeMode, domesticNode, foreignNode),
        system = null,
        logPath = logPath,
        ruleSetDir = ruleSetDir,
        listenPort = listenPort,
        clashApiPort = clashApiPort,
        proxyUsername = proxyUsername,
        proxyPassword = proxyPassword,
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
        proxyUsername: String? = null,
        proxyPassword: String? = null,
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
                    // 远程 DNS 每侧一个，走该侧节点：阿里 DoH（v0.4.7 改回，
                    // v0.4.5 的 Google DoH 是为 muse.ai 黑屏试的，后确认是
                    // 节点出口被 Meta 拒绝、与 DNS 无关，改回原来的阿里）。
                    for (side in sides) {
                        if (side.direct) continue
                        put(JSONObject().apply {
                            put("type", "https")
                            put("tag", side.remoteDnsTag)
                            put("server", "223.5.5.5")
                            put("tls", JSONObject().apply {
                                put("enabled", true)
                                put("server_name", "dns.alidns.com")
                            })
                            put("detour", side.proxyTag)
                        })
                    }
                    // 本地 DNS 直连阿里 DNS，解析节点域名和分流的国内域名。
                    // 不用 type=local：系统解析通道在部分机型上无回音
                    put(JSONObject().apply {
                        put("type", "udp")
                        put("tag", "local")
                        put("server", "223.5.5.5")
                        // 不写 detour：默认直连，写 detour=direct 内核会报
                        // "detour to an empty direct outbound makes no sense"
                    })
                })
                // DNS 规则按入口区分
                val dnsRules = JSONArray()
                for (side in sides) {
                    if (side.split) {
                        // 谷歌服务域名强制远程解析，不被国内规则截走（同旧版）
                        dnsRules.put(JSONObject().apply {
                            put("inbound", side.inboundTag)
                            put(
                                "domain_suffix",
                                JSONArray(
                                    listOf(
                                        "googleapis.com", "gvt1.com", "gvt2.com",
                                        "dl.google.com", "play.google.com",
                                        "android.clients.google.com",
                                    ),
                                ),
                            )
                            put("server", side.remoteDnsTag)
                        })
                        dnsRules.put(JSONObject().apply {
                            put("inbound", side.inboundTag)
                            put("rule_set", "geosite-cn")
                            put("server", "local")
                        })
                    }
                    // 该入口其余 DNS 走该侧远程（final 只能一个，靠入口规则兜底）
                    dnsRules.put(JSONObject().apply {
                        put("inbound", side.inboundTag)
                        put("server", if (side.direct) "local" else side.remoteDnsTag)
                    })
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
                            // 只绑回环 + 固定随机高端口 + 账密认证
                            // （v0.2.17 本机端口加锁）：本机其他 App
                            // 扫到端口没有账密也蹭不了代理。Gecko 走
                            // HTTP 代理 407 自动填账密（库存 SOCKS
                            // prefs 无账密字段），App 自发请求走
                            // SOCKS5 用户名/密码认证。
                            put("listen", "127.0.0.1")
                            put("listen_port", listenPort)
                            if (!proxyUsername.isNullOrBlank() &&
                                !proxyPassword.isNullOrBlank()
                            ) {
                                put("users", JSONArray().apply {
                                    put(JSONObject().apply {
                                        put("username", proxyUsername)
                                        put("password", proxyPassword)
                                    })
                                })
                            }
                        })
                        ProxySide.SYSTEM -> put(JSONObject().apply {
                            // 同 DigaBox 已验证参数：gvisor、纯 IPv4（只给 IPv4 地址）、
                            // strict_route 关、系统默认路由 + protect()
                            put("type", "tun")
                            put("tag", side.inboundTag)
                            put("address", JSONArray(listOf("172.19.0.1/30")))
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
                        // v0.4.8：去掉 v0.4.5 的 sniff 规则。深查确认域名
                        // 本就原样进 outbound（无 resolve 动作、geoip 规则
                        // 对域名不触发解析、全局模式无 geoip 仍黑屏），
                        // sniff 需在 SOCKS 应答前窥探 ClientHello，只会
                        // 增加握手延迟/取消风险，对黑屏无帮助。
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
                        // 局域网 / 私有地址直连
                        put(JSONObject().apply {
                            put("inbound", side.inboundTag)
                            put("ip_is_private", true)
                            put("outbound", "direct")
                        })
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
                            put(JSONObject().apply {
                                put("inbound", side.inboundTag)
                                put(
                                    "rule_set",
                                    JSONArray(listOf("geosite-cn", "geoip-cn")),
                                )
                                put("outbound", if (side.auto) side.cnTag else "direct")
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
                put("auto_detect_interface", false)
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
}
