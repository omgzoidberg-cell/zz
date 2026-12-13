package com.diga.gecko.parser

import java.util.Base64
import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.Protocol
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder

/**
 * 分享链接解析器：把 vless:// / hysteria2:// / hy2:// / vmess:// /
 * wireguard://（wg://）链接转换成 sing-box outbound JSON
 * （WireGuard 在 sing-box 1.11+ 是 endpoint，JSON 形态相同存 outboundJson，
 * ConfigBuilder 组装时放进 endpoints 数组）。扫码/粘贴/订阅共用。
 *
 * 支持的输入形态（parseText）：
 *  - 单条链接
 *  - 多行链接（每行一条，订阅内容粘贴过来就是这样）
 *  - 整体 Base64 编码的订阅文本
 *  - sing-box 完整 JSON 配置（提取其中的 vless / hysteria2 outbound）
 */
object LinkParser {

    class ParseException(message: String) : Exception(message)

    data class ImportResult(
        val nodes: List<NodeProfile>,
        val errors: List<String>,
        /** 无法识别被跳过的行数（订阅解析计数用）。 */
        val skipped: Int = 0,
    )

    fun parseText(text: String): ImportResult {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ImportResult(emptyList(), listOf("内容为空"))

        // sing-box JSON 配置
        if (trimmed.startsWith("{")) {
            return runCatching { ImportResult(parseSingBoxJson(trimmed), emptyList()) }
                .getOrElse { ImportResult(emptyList(), listOf("JSON 解析失败：${it.message}")) }
        }

        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val linkLines = lines.filter { isSupportedLink(it) }
        if (linkLines.isNotEmpty()) {
            val result = parseLines(linkLines)
            return result.copy(skipped = lines.size - linkLines.size)
        }

        // 可能是整体 Base64 的订阅内容，解开后再试一次
        val decoded = runCatching {
            String(Base64.getMimeDecoder().decode(trimmed), Charsets.UTF_8)
        }.getOrNull()
        if (decoded != null && decoded != trimmed) {
            val allLines = decoded.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val decodedLines = allLines.filter { isSupportedLink(it) }
            if (decodedLines.isNotEmpty()) {
                val result = parseLines(decodedLines)
                return result.copy(skipped = allLines.size - decodedLines.size)
            }
        }

        return ImportResult(
            emptyList(),
            listOf("没有找到可识别的节点链接"),
            skipped = lines.size,
        )
    }

    fun isSupportedLink(line: String): Boolean {
        val lower = line.lowercase()
        return lower.startsWith("vless://") ||
            lower.startsWith("hysteria2://") ||
            lower.startsWith("hy2://") ||
            lower.startsWith("vmess://") ||
            lower.startsWith("wireguard://") ||
            lower.startsWith("wg://")
    }

    private fun parseLines(lines: List<String>): ImportResult {
        val nodes = mutableListOf<NodeProfile>()
        val errors = mutableListOf<String>()
        for ((index, line) in lines.withIndex()) {
            runCatching { parseLink(line) }
                .onSuccess { nodes += it }
                .onFailure { errors += "第 ${index + 1} 条：${it.message}" }
        }
        return ImportResult(nodes, errors)
    }

    fun parseLink(link: String): NodeProfile {
        val lower = link.lowercase()
        return when {
            lower.startsWith("vless://") -> parseVless(link)
            lower.startsWith("hysteria2://") || lower.startsWith("hy2://") -> parseHysteria2(link)
            lower.startsWith("vmess://") -> parseVmess(link)
            lower.startsWith("wireguard://") || lower.startsWith("wg://") ->
                parseWireGuard(link)
            else -> throw ParseException("不支持的链接类型")
        }
    }

    // ---------------------------------------------------------------- VLESS

    private fun parseVless(link: String): NodeProfile {
        val parts = splitLink(link)
        val uuid = parts.userInfo ?: throw ParseException("缺少 UUID")
        if (uuid.isBlank()) throw ParseException("UUID 为空")
        val q = parts.query

        val outbound = JSONObject().apply {
            put("type", "vless")
            put("tag", "proxy")
            put("server", parts.host)
            put("server_port", parts.port)
            put("uuid", uuid)
            q["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
            q["packetEncoding"]?.takeIf { it.isNotBlank() }?.let { put("packet_encoding", it) }
        }

        // TLS / Reality
        val security = (q["security"] ?: "none").lowercase()
        if (security == "tls" || security == "reality") {
            val tls = JSONObject().apply {
                put("enabled", true)
                val sni = q["sni"]?.takeIf { it.isNotBlank() }
                    ?: q["host"]?.takeIf { it.isNotBlank() }
                    ?: parts.host
                put("server_name", sni)
                if (isTruthy(q["allowInsecure"]) || isTruthy(q["insecure"])) {
                    put("insecure", true)
                }
                q["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
                    put("alpn", JSONArray(alpn.split(",").map { it.trim() }))
                }
                q["fp"]?.takeIf { it.isNotBlank() }?.let { fp ->
                    put("utls", JSONObject().apply {
                        put("enabled", true)
                        put("fingerprint", fp)
                    })
                }
                if (security == "reality") {
                    val pbk = q["pbk"]?.takeIf { it.isNotBlank() }
                        ?: throw ParseException("Reality 缺少 pbk（public key）")
                    put("reality", JSONObject().apply {
                        put("enabled", true)
                        put("public_key", pbk)
                        q["sid"]?.takeIf { it.isNotBlank() }?.let { put("short_id", it) }
                    })
                }
            }
            outbound.put("tls", tls)
        }

        // 传输层
        val transportType = (q["type"] ?: "tcp").lowercase()
        val transport: JSONObject? = when (transportType) {
            "tcp", "raw", "none", "" -> {
                if ((q["headerType"] ?: "").lowercase() == "http") {
                    JSONObject().apply {
                        put("type", "http")
                        q["host"]?.takeIf { it.isNotBlank() }?.let {
                            put("host", JSONArray(it.split(",").map { h -> h.trim() }))
                        }
                        put("path", q["path"]?.takeIf { it.isNotBlank() } ?: "/")
                    }
                } else {
                    null
                }
            }
            "ws", "websocket" -> JSONObject().apply {
                put("type", "ws")
                put("path", q["path"]?.takeIf { it.isNotBlank() } ?: "/")
                q["host"]?.takeIf { it.isNotBlank() }?.let { host ->
                    put("headers", JSONObject().apply { put("Host", host) })
                }
                // ed=2048 表示 early data，sing-box 用 max_early_data 表达
                q["ed"]?.toIntOrNull()?.let { put("max_early_data", it) }
            }
            "grpc" -> JSONObject().apply {
                put("type", "grpc")
                put(
                    "service_name",
                    q["serviceName"]?.takeIf { it.isNotBlank() }
                        ?: q["path"]?.trim('/')?.takeIf { it.isNotBlank() }
                        ?: "",
                )
            }
            "httpupgrade" -> JSONObject().apply {
                put("type", "httpupgrade")
                q["host"]?.takeIf { it.isNotBlank() }?.let { put("host", it) }
                put("path", q["path"]?.takeIf { it.isNotBlank() } ?: "/")
            }
            "http", "h2" -> JSONObject().apply {
                put("type", "http")
                q["host"]?.takeIf { it.isNotBlank() }?.let {
                    put("host", JSONArray(it.split(",").map { h -> h.trim() }))
                }
                put("path", q["path"]?.takeIf { it.isNotBlank() } ?: "/")
            }
            "quic" -> JSONObject().apply { put("type", "quic") }
            "xhttp", "splithttp" -> throw ParseException(
                "xhttp 传输是 Xray 专有协议，sing-box 内核不支持",
            )
            else -> throw ParseException("不支持的传输类型：$transportType")
        }
        if (transport != null) outbound.put("transport", transport)

        return NodeProfile(
            name = parts.name ?: "${parts.host}:${parts.port}",
            protocol = Protocol.VLESS,
            server = parts.host,
            port = parts.port,
            rawLink = link,
            outboundJson = outbound.toString(),
        )
    }

    // ------------------------------------------------------------ Hysteria2

    private fun parseHysteria2(link: String): NodeProfile {
        val parts = splitLink(link)
        // 官方 hy2 的 userpass 认证就是把 user:pass 整体当密码，sing-box 同理
        val password = parts.userInfo ?: throw ParseException("缺少密码")
        if (password.isBlank()) throw ParseException("密码为空")
        val q = parts.query

        val outbound = JSONObject().apply {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", parts.host)
            // 端口跳跃：mport=20000-30000 或 20000,20001
            val mport = q["mport"]?.takeIf { it.isNotBlank() }
            if (mport != null) {
                val ranges = mport.split(",").map { seg ->
                    seg.trim().replace("-", ":")
                }
                put("server_ports", JSONArray(ranges))
                q["hopInterval"]?.takeIf { it.isNotBlank() }?.let {
                    put("hop_interval", if (it.all { c -> c.isDigit() }) "${it}s" else it)
                }
            } else {
                put("server_port", parts.port)
            }
            put("password", password)
            (q["upmbps"] ?: q["up"])?.toIntOrNull()?.let { put("up_mbps", it) }
            (q["downmbps"] ?: q["down"])?.toIntOrNull()?.let { put("down_mbps", it) }

            val obfs = q["obfs"]?.takeIf { it.isNotBlank() }
            if (obfs != null) {
                put("obfs", JSONObject().apply {
                    put("type", obfs)
                    put(
                        "password",
                        q["obfs-password"]?.takeIf { it.isNotBlank() }
                            ?: throw ParseException("obfs 缺少 obfs-password"),
                    )
                })
            }

            // hy2 必须走 TLS
            put("tls", JSONObject().apply {
                put("enabled", true)
                put(
                    "server_name",
                    q["sni"]?.takeIf { it.isNotBlank() }
                        ?: q["peer"]?.takeIf { it.isNotBlank() }
                        ?: parts.host,
                )
                if (isTruthy(q["insecure"]) || isTruthy(q["allowInsecure"])) {
                    put("insecure", true)
                }
                q["alpn"]?.takeIf { it.isNotBlank() }?.let { alpn ->
                    put("alpn", JSONArray(alpn.split(",").map { it.trim() }))
                }
            })
        }

        return NodeProfile(
            name = parts.name ?: "${parts.host}:${parts.port}",
            protocol = Protocol.HYSTERIA2,
            server = parts.host,
            port = parts.port,
            rawLink = link,
            outboundJson = outbound.toString(),
        )
    }


    // ---------------------------------------------------------------- VMess

    /**
     * VMess 两种形态：
     *  - 经典 vmess://base64(JSON)：字段 ps/add/port/id/aid/scy/net/type/host/path/tls/sni/alpn/fp
     *  - 新式 vmess://uuid@host:port?security=&type=&host=&path=&sni=#name
     */
    private fun parseVmess(link: String): NodeProfile {
        val rest = link.substringAfter("://").trim()
        // 新式带 @ 的按通用拆分；经典形态是整段 base64
        if (!rest.contains('@')) {
            val jsonText = decodeBase64Loose(rest.substringBefore('#'))
                ?: throw ParseException("VMess base64 解码失败")
            val json = runCatching { JSONObject(jsonText) }.getOrElse {
                throw ParseException("VMess JSON 解析失败")
            }
            val server = json.optString("add").takeIf { it.isNotBlank() }
                ?: throw ParseException("VMess 缺少服务器地址 add")
            val port = json.optString("port").toIntOrNull()
                ?: json.optInt("port", 0).takeIf { it > 0 }
                ?: throw ParseException("VMess 端口格式错误")
            val uuid = json.optString("id").takeIf { it.isNotBlank() }
                ?: throw ParseException("VMess 缺少 UUID id")
            val outbound = vmessOutbound(
                server = server,
                port = port,
                uuid = uuid,
                security = json.optString("scy").takeIf { it.isNotBlank() } ?: "auto",
                alterId = json.optString("aid").toIntOrNull() ?: json.optInt("aid", 0),
                network = json.optString("net").takeIf { it.isNotBlank() } ?: "tcp",
                headerType = json.optString("type"),
                host = json.optString("host").takeIf { it.isNotBlank() },
                path = json.optString("path").takeIf { it.isNotBlank() },
                tls = json.optString("tls").equals("tls", ignoreCase = true),
                sni = json.optString("sni").takeIf { it.isNotBlank() },
                alpn = json.optString("alpn").takeIf { it.isNotBlank() },
                fingerprint = json.optString("fp").takeIf { it.isNotBlank() },
                serviceName = json.optString("path").takeIf { it.isNotBlank() },
            )
            return NodeProfile(
                name = json.optString("ps").takeIf { it.isNotBlank() } ?: "$server:$port",
                protocol = Protocol.VMESS,
                server = server,
                port = port,
                rawLink = link,
                outboundJson = outbound.toString(),
            )
        }
        val parts = splitLink(link)
        val uuid = parts.userInfo?.takeIf { it.isNotBlank() }
            ?: throw ParseException("VMess 缺少 UUID")
        val q = parts.query
        val security = (q["security"] ?: "none").lowercase()
        val outbound = vmessOutbound(
            server = parts.host,
            port = parts.port,
            uuid = uuid,
            security = q["encryption"]?.takeIf { it.isNotBlank() }
                ?: q["scy"]?.takeIf { it.isNotBlank() } ?: "auto",
            alterId = q["alterId"]?.toIntOrNull() ?: q["aid"]?.toIntOrNull() ?: 0,
            network = (q["type"] ?: q["net"] ?: "tcp").lowercase(),
            headerType = q["headerType"] ?: "",
            host = q["host"]?.takeIf { it.isNotBlank() },
            path = q["path"]?.takeIf { it.isNotBlank() },
            tls = security == "tls",
            sni = q["sni"]?.takeIf { it.isNotBlank() },
            alpn = q["alpn"]?.takeIf { it.isNotBlank() },
            fingerprint = q["fp"]?.takeIf { it.isNotBlank() },
            serviceName = q["serviceName"]?.takeIf { it.isNotBlank() }
                ?: q["path"]?.takeIf { it.isNotBlank() },
            insecure = isTruthy(q["allowInsecure"]) || isTruthy(q["insecure"]),
        )
        return NodeProfile(
            name = parts.name ?: "${parts.host}:${parts.port}",
            protocol = Protocol.VMESS,
            server = parts.host,
            port = parts.port,
            rawLink = link,
            outboundJson = outbound.toString(),
        )
    }

    private fun vmessOutbound(
        server: String,
        port: Int,
        uuid: String,
        security: String,
        alterId: Int,
        network: String,
        headerType: String,
        host: String?,
        path: String?,
        tls: Boolean,
        sni: String?,
        alpn: String?,
        fingerprint: String?,
        serviceName: String?,
        insecure: Boolean = false,
    ): JSONObject {
        val outbound = JSONObject().apply {
            put("type", "vmess")
            put("tag", "proxy")
            put("server", server)
            put("server_port", port)
            put("uuid", uuid)
            put("security", security)
            put("alter_id", alterId)
        }
        if (tls) {
            outbound.put("tls", JSONObject().apply {
                put("enabled", true)
                put("server_name", sni ?: host ?: server)
                if (insecure) put("insecure", true)
                alpn?.let { put("alpn", JSONArray(it.split(",").map { a -> a.trim() })) }
                fingerprint?.let { fp ->
                    put("utls", JSONObject().apply {
                        put("enabled", true)
                        put("fingerprint", fp)
                    })
                }
            })
        }
        val transport: JSONObject? = when (network.lowercase()) {
            "tcp", "raw", "none", "" -> {
                if (headerType.lowercase() == "http") {
                    JSONObject().apply {
                        put("type", "http")
                        host?.let {
                            put("host", JSONArray(it.split(",").map { h -> h.trim() }))
                        }
                        put("path", path ?: "/")
                    }
                } else {
                    null
                }
            }
            "ws", "websocket" -> JSONObject().apply {
                put("type", "ws")
                put("path", path ?: "/")
                host?.let { put("headers", JSONObject().apply { put("Host", it) }) }
            }
            "grpc" -> JSONObject().apply {
                put("type", "grpc")
                put("service_name", serviceName?.trim('/') ?: "")
            }
            "http", "h2" -> JSONObject().apply {
                put("type", "http")
                host?.let {
                    put("host", JSONArray(it.split(",").map { h -> h.trim() }))
                }
                put("path", path ?: "/")
            }
            "httpupgrade" -> JSONObject().apply {
                put("type", "httpupgrade")
                host?.let { put("host", it) }
                put("path", path ?: "/")
            }
            "quic" -> JSONObject().apply { put("type", "quic") }
            "kcp", "mkcp" -> throw ParseException("kcp 传输 sing-box 内核不支持")
            else -> throw ParseException("不支持的 VMess 传输类型：$network")
        }
        if (transport != null) outbound.put("transport", transport)
        return outbound
    }

    // ------------------------------------------------------------ WireGuard

    /**
     * WireGuard 链接常见形态：
     * wireguard://<privateKey>@host:port?publickey=&presharedkey=&address=
     *   10.0.0.2/32&allowedips=0.0.0.0/0&mtu=1280&reserved=1,2,3&keepalive=25#name
     * 参数名大小写/下划线各面板不一，逐个别名兼容。私钥在 userinfo 里是
     * base64（含 + / =），不能用 URLDecoder（会把 + 变空格），只做百分号解码。
     * sing-box 1.11+ WireGuard 是 endpoint，JSON 存 outboundJson，
     * ConfigBuilder 放进 endpoints 数组按 tag 路由。
     */
    private fun parseWireGuard(link: String): NodeProfile {
        val parts = splitLink(link, decodeUserInfo = false)
        val q = parts.query
        fun param(vararg names: String): String? {
            for (name in names) {
                q[name]?.takeIf { it.isNotBlank() }?.let { return it }
                // 参数名大小写不敏感再找一遍
                val hit = q.entries.firstOrNull {
                    it.key.equals(name, ignoreCase = true) && it.value.isNotBlank()
                }
                if (hit != null) return hit.value
            }
            return null
        }
        val privateKey = parts.userInfo?.let { percentDecode(it) }
            ?.takeIf { it.isNotBlank() }
            ?: param("privatekey", "privateKey", "private_key")
            ?: throw ParseException("WireGuard 缺少私钥")
        val publicKey = param(
            "publickey", "publicKey", "public_key", "peerPublicKey", "peer_public_key",
        ) ?: throw ParseException("WireGuard 缺少对端公钥 publickey")
        val addresses = param("address", "addresses", "localAddress", "ip")
            ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: listOf("10.0.0.2/32")
        val allowedIps = param("allowedips", "allowedIPs", "allowed_ips")
            ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: listOf("0.0.0.0/0")
        val endpoint = JSONObject().apply {
            put("type", "wireguard")
            put("tag", "proxy")
            param("mtu")?.toIntOrNull()?.let { put("mtu", it) }
            put("address", JSONArray(addresses))
            put("private_key", privateKey)
            put("peers", JSONArray().put(JSONObject().apply {
                put("address", parts.host)
                put("port", parts.port)
                put("public_key", publicKey)
                param("presharedkey", "preSharedKey", "pre_shared_key", "psk")
                    ?.let { put("pre_shared_key", it) }
                put("allowed_ips", JSONArray(allowedIps))
                param("keepalive", "persistentKeepalive", "persistent_keepalive_interval")
                    ?.toIntOrNull()?.let { put("persistent_keepalive_interval", it) }
                param("reserved")?.let { raw ->
                    val bytes = parseReserved(raw)
                    if (bytes != null) put("reserved", JSONArray(bytes))
                }
            }))
        }
        return NodeProfile(
            name = parts.name ?: "${parts.host}:${parts.port}",
            protocol = Protocol.WIREGUARD,
            server = parts.host,
            port = parts.port,
            rawLink = link,
            outboundJson = endpoint.toString(),
        )
    }

    /** reserved 三字节：逗号分隔数字，或 base64 编码的 3 字节。 */
    private fun parseReserved(raw: String): List<Int>? {
        val nums = raw.split(",").map { it.trim().toIntOrNull() }
        if (nums.size == 3 && nums.all { it != null && it in 0..255 }) {
            return nums.filterNotNull()
        }
        val decoded = runCatching {
            Base64.getMimeDecoder().decode(raw)
        }.getOrNull()
        if (decoded != null && decoded.size == 3) {
            return decoded.map { it.toInt() and 0xFF }
        }
        return null
    }

    /** 宽容 base64 解码：补 padding、兼容 url-safe 字符。 */
    private fun decodeBase64Loose(text: String): String? {
        val cleaned = text.trim().replace('-', '+').replace('_', '/')
            .filter { !it.isWhitespace() }
        val padded = cleaned + "=".repeat((4 - cleaned.length % 4) % 4)
        return runCatching {
            String(Base64.getMimeDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull()
    }

    /** 只解 %XX，不把 + 变空格（WireGuard 私钥 base64 含 +）。 */
    private fun percentDecode(s: String): String {
        if (!s.contains('%')) return s
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < s.length) {
            if (s[i] == '%' && i + 2 < s.length) {
                val hex = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (hex != null) {
                    bytes += hex.toByte()
                    i += 3
                    continue
                }
            }
            s[i].toString().toByteArray(Charsets.UTF_8).forEach { bytes += it }
            i++
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }

    // ------------------------------------------------------- sing-box JSON

    private fun parseSingBoxJson(text: String): List<NodeProfile> {
        val root = JSONObject(text)
        val outbounds = root.optJSONArray("outbounds")
            ?: throw ParseException("JSON 里没有 outbounds")
        val nodes = mutableListOf<NodeProfile>()
        for (i in 0 until outbounds.length()) {
            val ob = outbounds.optJSONObject(i) ?: continue
            val type = ob.optString("type")
            val protocol = when (type) {
                "vless" -> Protocol.VLESS
                "hysteria2" -> Protocol.HYSTERIA2
                "vmess" -> Protocol.VMESS
                else -> continue
            }
            val server = ob.optString("server")
            if (server.isBlank()) continue
            val port = ob.optInt("server_port", 443)
            val copy = JSONObject(ob.toString()).apply { put("tag", "proxy") }
            nodes += NodeProfile(
                name = ob.optString("tag").takeIf { it.isNotBlank() && it != "proxy" }
                    ?: "$server:$port",
                protocol = protocol,
                server = server,
                port = port,
                rawLink = "",
                outboundJson = copy.toString(),
            )
        }
        // WireGuard 在 sing-box 配置里是 endpoints 数组
        val endpoints = root.optJSONArray("endpoints")
        if (endpoints != null) {
            for (i in 0 until endpoints.length()) {
                val ep = endpoints.optJSONObject(i) ?: continue
                if (ep.optString("type") != "wireguard") continue
                val peer = ep.optJSONArray("peers")?.optJSONObject(0) ?: continue
                val server = peer.optString("address")
                if (server.isBlank()) continue
                val port = peer.optInt("port", 51820)
                val copy = JSONObject(ep.toString()).apply { put("tag", "proxy") }
                nodes += NodeProfile(
                    name = ep.optString("tag").takeIf { it.isNotBlank() && it != "proxy" }
                        ?: "$server:$port",
                    protocol = Protocol.WIREGUARD,
                    server = server,
                    port = port,
                    rawLink = "",
                    outboundJson = copy.toString(),
                )
            }
        }
        if (nodes.isEmpty()) throw ParseException("JSON 里没有可用节点")
        return nodes
    }

    // ------------------------------------------------------------ 链接拆分

    private data class LinkParts(
        val userInfo: String?,
        val host: String,
        val port: Int,
        val query: Map<String, String>,
        val name: String?,
    )

    /**
     * 手工拆链接而不用 java.net.URI：分享链接里经常有未转义的字符，
     * URI 解析容易直接抛异常；手工拆更宽容。
     * 格式：scheme://[userinfo@]host:port[?query][#name]
     */
    private fun splitLink(link: String, decodeUserInfo: Boolean = true): LinkParts {
        var rest = link.substringAfter("://")

        var name: String? = null
        val hashIdx = rest.indexOf('#')
        if (hashIdx >= 0) {
            name = urlDecode(rest.substring(hashIdx + 1)).takeIf { it.isNotBlank() }
            rest = rest.substring(0, hashIdx)
        }

        var queryString = ""
        val qIdx = rest.indexOf('?')
        if (qIdx >= 0) {
            queryString = rest.substring(qIdx + 1)
            rest = rest.substring(0, qIdx)
        }
        // 去掉尾部斜杠（有些面板生成的链接带 /）
        rest = rest.trimEnd('/')

        var userInfo: String? = null
        val atIdx = rest.lastIndexOf('@')
        if (atIdx >= 0) {
            userInfo = if (decodeUserInfo) {
                urlDecode(rest.substring(0, atIdx))
            } else {
                rest.substring(0, atIdx)
            }
            rest = rest.substring(atIdx + 1)
        }

        // host:port，兼容 IPv6 [::1]:443
        val host: String
        val port: Int
        if (rest.startsWith("[")) {
            val closeIdx = rest.indexOf(']')
            if (closeIdx < 0) throw ParseException("IPv6 地址格式错误")
            host = rest.substring(1, closeIdx)
            val portPart = rest.substring(closeIdx + 1).removePrefix(":")
            port = portPart.toIntOrNull() ?: 443
        } else {
            val colonIdx = rest.lastIndexOf(':')
            if (colonIdx >= 0) {
                host = rest.substring(0, colonIdx)
                port = rest.substring(colonIdx + 1).toIntOrNull()
                    ?: throw ParseException("端口格式错误")
            } else {
                host = rest
                port = 443
            }
        }
        if (host.isBlank()) throw ParseException("缺少服务器地址")
        if (port !in 1..65535) throw ParseException("端口超出范围：$port")

        val query = mutableMapOf<String, String>()
        if (queryString.isNotEmpty()) {
            for (pair in queryString.split("&")) {
                if (pair.isEmpty()) continue
                val eq = pair.indexOf('=')
                if (eq >= 0) {
                    // 查询参数只做百分号解码：WireGuard 公钥 base64 含 +，
                    // URLDecoder 会把 + 变空格弄坏密钥
                    query[percentDecode(pair.substring(0, eq))] =
                        percentDecode(pair.substring(eq + 1))
                } else {
                    query[percentDecode(pair)] = ""
                }
            }
        }

        return LinkParts(userInfo, host, port, query, name)
    }

    private fun urlDecode(s: String): String =
        runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun isTruthy(v: String?): Boolean =
        v == "1" || v.equals("true", ignoreCase = true)
}
