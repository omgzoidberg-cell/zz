package com.diga.gecko.data

/**
 * 订阅更新合并纯逻辑：用新节点替换某订阅名下的旧节点，
 * 手动添加的节点（subscriptionId 为 null 或属于其他订阅）原样保留。
 * 当前选中 / 国内 / 国外节点若属于该订阅，尽量按 服务器+端口+名称 匹配到新节点，
 * 匹配不到时选中节点回退到新节点第一个（没有新节点则回退到剩余节点第一个），
 * 国内/国外节点回退为 null。匹配成功的旧→新 id 映射一并返回，供流量统计迁移。
 */
object SubscriptionLogic {

    data class MergeResult(
        val nodes: List<NodeProfile>,
        val selectedId: String?,
        val domesticId: String?,
        val foreignId: String?,
        /** 旧节点 id → 新节点 id（匹配成功才有），供流量等按 id 的数据迁移。 */
        val idMapping: Map<String, String>,
        /** 原选中节点属于该订阅且没匹配上、被迫换了节点。 */
        val selectedReplaced: Boolean,
    )

    fun replaceSubscriptionNodes(
        existing: List<NodeProfile>,
        subscriptionId: String,
        newNodes: List<NodeProfile>,
        selectedId: String?,
        domesticId: String?,
        foreignId: String?,
    ): MergeResult {
        val tagged = newNodes.map { it.copy(subscriptionId = subscriptionId) }
        val oldSubNodes = existing.filter { it.subscriptionId == subscriptionId }
        val kept = existing.filter { it.subscriptionId != subscriptionId }

        // 旧节点 → 新节点匹配：先 服务器+端口+名称，再 服务器+端口，再 名称；
        // 每个新节点只被一个旧节点占用，避免多个旧 id 映射到同一新节点。
        val usedNewIds = mutableSetOf<String>()
        val mapping = mutableMapOf<String, String>()
        fun match(old: NodeProfile, predicate: (NodeProfile) -> Boolean): NodeProfile? =
            tagged.firstOrNull { it.id !in usedNewIds && predicate(it) }
        for (old in oldSubNodes) {
            val hit = match(old) {
                it.server == old.server && it.port == old.port && it.name == old.name
            } ?: match(old) {
                it.server == old.server && it.port == old.port
            } ?: match(old) { it.name == old.name }
            if (hit != null) {
                usedNewIds += hit.id
                mapping[old.id] = hit.id
            }
        }

        val merged = kept + tagged

        fun remap(id: String?): String? {
            if (id == null) return null
            if (merged.any { it.id == id }) return id
            return mapping[id]
        }

        val remappedSelected = remap(selectedId)
        val selectedReplaced = selectedId != null && remappedSelected == null
        val finalSelected = remappedSelected
            ?: tagged.firstOrNull()?.id
            ?: merged.firstOrNull()?.id

        return MergeResult(
            nodes = merged,
            selectedId = finalSelected,
            domesticId = remap(domesticId),
            foreignId = remap(foreignId),
            idMapping = mapping,
            selectedReplaced = selectedReplaced,
        )
    }
}
