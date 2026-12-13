package com.diga.gecko.core

/**
 * 节点健康相关的纯逻辑：自动选优、故障切换判断、订阅到期判断。
 * 只依赖 kotlin 标准库，不碰 Android / 网络，方便 JVM 单元测试；
 * 延迟测量、切换动作、订阅拉取由集成层负责。
 */
object NodeHealth {

    /**
     * 从延迟表里选延迟最小的节点 id。
     * - 延迟为 null（测不通 / 未测）的节点不选；
     * - [excludeId] 指定的节点排除（故障切换时排除当前坏节点）；
     * - 全部不可用返回 null；
     * - 并列时确定性地按 id 字典序取第一个，避免每次结果飘移。
     */
    fun pickFastest(latencies: Map<String, Long?>, excludeId: String? = null): String? {
        return latencies.entries
            .filter { it.key != excludeId && it.value != null }
            .minWithOrNull(compareBy({ it.value }, { it.key }))
            ?.key
    }

    /** 连续失败次数达到阈值（默认 3 次）就该故障切换。 */
    fun shouldFailover(consecutiveFailures: Int, threshold: Int = 3): Boolean =
        consecutiveFailures >= threshold

    /**
     * 订阅是否到期该自动更新：
     * - [intervalHours] <= 0 表示关闭自动更新，永不到期；
     * - [updatedAt] <= 0 表示从未更新过，视为到期；
     * - 距上次更新已满 [intervalHours] 小时（含恰好相等）视为到期。
     * 时间均为 epoch 毫秒。
     */
    fun isSubscriptionDue(updatedAt: Long, intervalHours: Int, now: Long): Boolean {
        if (intervalHours <= 0) return false
        if (updatedAt <= 0) return true
        val intervalMs = intervalHours.toLong() * 60L * 60L * 1000L
        return now - updatedAt >= intervalMs
    }
}
