package com.diga.gecko.core

/**
 * v0.2.26 纯逻辑：代理界面显示 sing-box 内核版本号。
 *
 * 单一来源：优先运行时从 libbox 的 Libbox.version() 读取
 * （调用方 MainActivity 传入，读不到传 null）；读不到时用
 * [FALLBACK_SING_BOX_VERSION] 兜底。该常量是本仓库里内核
 * 版本号的唯一写死处——换 libbox.aar 时只改这一处，界面
 * 与测试都引用它，不再别处写死版本号。
 */
object V0226Logic {

    /** 内核版本兜底常量（与本版集成的 libbox.aar 对应）。 */
    const val FALLBACK_SING_BOX_VERSION = "1.14.9"

    /**
     * 代理界面内核版本小字，形如「sing-box vX.Y.Z」。
     * [runtimeVersion] 为 Libbox.version() 的返回值：非空
     * 以它为准（去掉可能带的前缀 v），为空/空白用兜底常量。
     */
    fun singBoxVersionLabel(runtimeVersion: String?): String {
        val version = runtimeVersion?.trim()
            ?.removePrefix("v")?.removePrefix("V")?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: FALLBACK_SING_BOX_VERSION
        return "sing-box v$version"
    }
}
