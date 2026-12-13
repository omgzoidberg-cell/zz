package com.diga.gecko.data

import org.json.JSONObject
import java.util.UUID

enum class Protocol(val label: String) {
    VLESS("VLESS"),
    HYSTERIA2("Hysteria2"),
    VMESS("VMess"),
    WIREGUARD("WireGuard"),
}

/**
 * 一个节点。outboundJson 是已经转换好的 sing-box outbound 配置（JSON 字符串），
 * 连接时由 ConfigBuilder 把它组装进完整的 sing-box 配置。
 * rawLink 保留原始分享链接，方便导出/分享和重新解析。
 */
data class NodeProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val protocol: Protocol,
    val server: String,
    val port: Int,
    val rawLink: String,
    val outboundJson: String,
    /** 来自哪个订阅（订阅 id）；手动导入为 null。v0.2.0 新增，旧数据无此字段兼容。 */
    val subscriptionId: String? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("protocol", protocol.name)
        put("server", server)
        put("port", port)
        put("rawLink", rawLink)
        put("outboundJson", outboundJson)
        put("subscriptionId", subscriptionId ?: "")
    }

    companion object {
        fun fromJson(json: JSONObject): NodeProfile = NodeProfile(
            id = json.optString("id", UUID.randomUUID().toString()),
            name = json.optString("name", "未命名节点"),
            protocol = runCatching { Protocol.valueOf(json.getString("protocol")) }
                .getOrDefault(Protocol.VLESS),
            server = json.optString("server"),
            port = json.optInt("port"),
            rawLink = json.optString("rawLink"),
            outboundJson = json.optString("outboundJson"),
            subscriptionId = json.optString("subscriptionId").takeIf { it.isNotBlank() },
        )
    }
}
