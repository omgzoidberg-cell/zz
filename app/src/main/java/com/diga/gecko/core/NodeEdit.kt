package com.diga.gecko.core

import com.diga.gecko.data.NodeProfile
import com.diga.gecko.data.Protocol
import com.diga.gecko.parser.LinkParser
import org.json.JSONArray
import org.json.JSONObject

/**
 * 节点详情编辑（v0.2.1，参照 z v0.1.19 节点详情页）。
 * 把 outboundJson 拆成表单字段，保存时写回并重新生成 outbound；
 * 分享链接改动则按新链接重新解析（保留 id 与订阅来源）。
 */
object NodeEditLogic {

    data class Field(val key: String, val label: String, val value: String)

    fun fields(node: NodeProfile): List<Field> {
        val ob = runCatching { JSONObject(node.outboundJson) }
            .getOrDefault(JSONObject())
        val tls = ob.optJSONObject("tls")
        val transport = ob.optJSONObject("transport")
        val peer = ob.optJSONArray("peers")?.optJSONObject(0)
        val out = mutableListOf<Field>()
        out += Field("name", "名称", node.name)
        out += Field("server", "服务器", node.server)
        out += Field("port", "端口", node.port.toString())
        when (node.protocol) {
            Protocol.VLESS, Protocol.VMESS ->
                out += Field("credential", "UUID", ob.optString("uuid"))
            Protocol.HYSTERIA2 ->
                out += Field("credential", "密码", ob.optString("password"))
            Protocol.WIREGUARD ->
                out += Field("credential", "私钥", ob.optString("private_key"))
        }
        if (node.protocol != Protocol.WIREGUARD) {
            out += Field("sni", "SNI", tls?.optString("server_name") ?: "")
        }
        if (node.protocol == Protocol.VLESS || node.protocol == Protocol.VMESS) {
            out += Field("transport", "传输方式", transport?.optString("type") ?: "tcp")
            val path = transport?.optString("path")?.takeIf { it.isNotBlank() }
                ?: transport?.optString("service_name") ?: ""
            out += Field("path", "传输路径", path)
            val host = transport?.optJSONObject("headers")?.optString("Host")
                ?.takeIf { it.isNotBlank() }
                ?: transport?.optString("host")?.takeIf { it.isNotBlank() }
                ?: transport?.optJSONArray("host")?.let { arr ->
                    (0 until arr.length()).joinToString(",") { arr.optString(it) }
                } ?: ""
            out += Field("host", "Host", host)
        }
        if (node.protocol == Protocol.VLESS) {
            out += Field("flow", "Flow", ob.optString("flow"))
        }
        if (node.protocol == Protocol.VMESS) {
            out += Field("security", "加密方式", ob.optString("security", "auto"))
            out += Field("alter_id", "AlterId", ob.optInt("alter_id", 0).toString())
        }
        if (node.protocol == Protocol.HYSTERIA2) {
            out += Field(
                "obfs_password", "混淆密码",
                ob.optJSONObject("obfs")?.optString("password") ?: "",
            )
        }
        if (node.protocol == Protocol.WIREGUARD) {
            out += Field("public_key", "对端公钥", peer?.optString("public_key") ?: "")
            out += Field(
                "address", "本地地址",
                ob.optJSONArray("address")?.let { arr ->
                    (0 until arr.length()).joinToString(",") { arr.optString(it) }
                } ?: "",
            )
            out += Field(
                "allowed_ips", "AllowedIPs",
                peer?.optJSONArray("allowed_ips")?.let { arr ->
                    (0 until arr.length()).joinToString(",") { arr.optString(it) }
                } ?: "",
            )
        }
        return out
    }

    /** 保存表单。values 为 key -> 文本；校验失败抛 IllegalArgumentException。 */
    fun apply(node: NodeProfile, values: Map<String, String>): NodeProfile {
        fun v(key: String) = values[key]?.trim() ?: ""
        val name = v("name").ifBlank { node.name }
        val server = v("server")
        require(server.isNotBlank()) { "服务器不能为空" }
        val port = v("port").toIntOrNull()
        require(port != null && port in 1..65535) { "端口不正确" }
        val credential = v("credential")
        require(credential.isNotBlank()) { "UUID/密码不能为空" }

        val ob = runCatching { JSONObject(node.outboundJson) }
            .getOrDefault(JSONObject())
        when (node.protocol) {
            Protocol.WIREGUARD -> {
                ob.put("private_key", credential)
                val peers = ob.optJSONArray("peers") ?: JSONArray()
                val peer = peers.optJSONObject(0) ?: JSONObject()
                peer.put("address", server)
                peer.put("port", port)
                if (v("public_key").isNotBlank()) {
                    peer.put("public_key", v("public_key"))
                }
                splitList(v("allowed_ips")).takeIf { it.isNotEmpty() }?.let {
                    peer.put("allowed_ips", JSONArray(it))
                }
                if (peers.length() == 0) peers.put(peer)
                ob.put("peers", peers)
                splitList(v("address")).takeIf { it.isNotEmpty() }?.let {
                    ob.put("address", JSONArray(it))
                }
            }
            else -> {
                ob.put("server", server)
                ob.put("server_port", port)
                when (node.protocol) {
                    Protocol.VLESS, Protocol.VMESS -> ob.put("uuid", credential)
                    Protocol.HYSTERIA2 -> ob.put("password", credential)
                    else -> Unit
                }
                applySni(ob, v("sni"), node.protocol == Protocol.HYSTERIA2)
                if (node.protocol == Protocol.VLESS) {
                    putOrRemove(ob, "flow", v("flow"))
                }
                if (node.protocol == Protocol.VMESS) {
                    putOrRemove(ob, "security", v("security").ifBlank { "auto" })
                    ob.put("alter_id", v("alter_id").toIntOrNull() ?: 0)
                }
                if (node.protocol == Protocol.HYSTERIA2) {
                    if (v("obfs_password").isBlank()) {
                        ob.remove("obfs")
                    } else {
                        val obfs = ob.optJSONObject("obfs") ?: JSONObject()
                        if (!obfs.has("type")) obfs.put("type", "salamander")
                        obfs.put("password", v("obfs_password"))
                        ob.put("obfs", obfs)
                    }
                }
                if (node.protocol == Protocol.VLESS ||
                    node.protocol == Protocol.VMESS
                ) {
                    applyTransport(ob, v("transport"), v("path"), v("host"))
                }
            }
        }
        return node.copy(
            name = name, server = server, port = port,
            outboundJson = ob.toString(),
        )
    }

    /** 分享链接改动后重新解析，保留原 id 与订阅来源；解析失败抛异常。 */
    fun applyLink(node: NodeProfile, link: String): NodeProfile {
        val result = LinkParser.parseText(link.trim())
        val parsed = result.nodes.firstOrNull()
            ?: throw IllegalArgumentException(
                result.errors.firstOrNull() ?: "链接无法解析",
            )
        return parsed.copy(id = node.id, subscriptionId = node.subscriptionId)
    }

    private fun splitList(text: String): List<String> =
        text.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private fun putOrRemove(ob: JSONObject, key: String, value: String) {
        if (value.isBlank()) ob.remove(key) else ob.put(key, value)
    }

    private fun applySni(ob: JSONObject, sni: String, forceTls: Boolean) {
        val tls = ob.optJSONObject("tls")
        if (sni.isBlank() && !forceTls) {
            // 原本有 TLS 但 SNI 清空：只删 server_name，保留 TLS 开关与其它项
            tls?.remove("server_name")
            return
        }
        val target = tls ?: JSONObject()
        target.put("enabled", true)
        if (sni.isNotBlank()) target.put("server_name", sni)
        ob.put("tls", target)
    }

    private fun applyTransport(
        ob: JSONObject, typeRaw: String, path: String, host: String,
    ) {
        val type = typeRaw.lowercase().ifBlank { "tcp" }
        if (type == "tcp" || type == "none") {
            ob.remove("transport")
            return
        }
        val old = ob.optJSONObject("transport")
        // 传输类型没变时保留原对象（early data 等附加字段不丢）
        val transport = if (old != null && old.optString("type") == type) {
            old
        } else {
            JSONObject().put("type", type)
        }
        when (type) {
            "ws" -> {
                transport.put("path", path.ifBlank { "/" })
                if (host.isBlank()) {
                    transport.remove("headers")
                } else {
                    val headers = transport.optJSONObject("headers") ?: JSONObject()
                    headers.put("Host", host)
                    transport.put("headers", headers)
                }
            }
            "grpc" -> transport.put("service_name", path.trim('/'))
            "httpupgrade" -> {
                transport.put("path", path.ifBlank { "/" })
                putOrRemove(transport, "host", host)
            }
            "http", "h2" -> {
                transport.put("type", "http")
                transport.put("path", path.ifBlank { "/" })
                if (host.isBlank()) {
                    transport.remove("host")
                } else {
                    transport.put("host", JSONArray(splitList(host)))
                }
            }
            else -> {
                if (path.isNotBlank()) transport.put("path", path)
                if (host.isNotBlank()) transport.put("host", host)
            }
        }
        ob.put("transport", transport)
    }
}
