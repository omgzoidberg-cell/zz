package com.diga.gecko.core

import java.util.zip.Inflater

/**
 * v0.2.18 纯逻辑：DNS 加密备用 / 系统侧嗅探参数 / 规则集校验与
 * 来源 / 内核切换计划 / 节点健康状态机 / 浏览器开关恢复决策。
 * 只依赖 java.* 与同包枚举，方便 JVM 单元测试；实际下载、落盘、
 * 内核启停由集成层（MainActivity / CoreController / ProxyManager）做。
 */
object V0218Logic {

    // ------------------------------------------------ DNS 加密与备用

    /**
     * 本地解析（直连）：阿里 DoH。v0.2.18 从明文 UDP 223.5.5.5 改
     * 加密 DoH 直连（不写 detour，写 detour=direct 内核会拒绝，
     * 同旧注释）。节点域名解析 default_domain_resolver 指向它，
     * 不再明文泄漏节点域名。
     */
    const val LOCAL_DOH_SERVER = "223.5.5.5"
    const val LOCAL_DOH_NAME = "dns.alidns.com"
    const val LOCAL_DNS_TAG = "local"

    /**
     * 本地备用（直连）：腾讯 DoH，与阿里不同服务商，阿里 DoH
     * 整体故障时才切。直连可达、证书名 doh.pub。
     */
    const val LOCAL_BACKUP_DOH_SERVER = "119.29.29.29"
    const val LOCAL_BACKUP_DOH_NAME = "doh.pub"
    const val LOCAL_BACKUP_DNS_TAG = "local-backup"

    /**
     * 远程解析主：阿里 DoH 走同侧节点 detour（沿用 v0.4.7 选择，
     * 国内节点出口可达、国外出口亦可达）。
     */
    const val REMOTE_DOH_SERVER = "223.5.5.5"
    const val REMOTE_DOH_NAME = "dns.alidns.com"

    /**
     * 远程解析备用：腾讯 DoH 走同侧节点 detour。
     * 没选 Cloudflare 1.1.1.1 / Google 8.8.8.8 的原因：分流/自动
     * 的国内节点出口在国内，这两家 DoH 经国内出口经常连不上，
     * 备用等于摆设；腾讯 DoH 国内、国外出口都可达，且与阿里
     * 不同服务商，主备不会同因故障。代价：解析结果带国内
     * 视角（与主阿里同为国内视角，行为一致不新增偏差）。
     */
    const val REMOTE_BACKUP_DOH_SERVER = "119.29.29.29"
    const val REMOTE_BACKUP_DOH_NAME = "doh.pub"

    /** 每侧远程 DNS tag：主 remote-<side>，备用 remote-<side>-backup。 */
    fun remoteDnsTag(side: ProxySide): String =
        "remote-${side.name.lowercase()}"

    fun remoteBackupDnsTag(side: ProxySide): String =
        "remote-${side.name.lowercase()}-backup"

    /**
     * 主 DNS evaluate 等待上限：主挂死时最多等这么久就切备用，
     * 不等内核默认 DNS 超时。主正常应答时无额外延迟（顺序
     * evaluate -> respond，不并行双发省流量/电量）。
     */
    const val DNS_PRIMARY_TIMEOUT = "5s"

    /**
     * DNS 主备判定（与 ConfigBuilder 生成的 evaluate/respond
     * 规则一一对应，可单测）：主查询传输错误（超时/连不上）
     * 或应答 rcode 不是 NOERROR/NXDOMAIN（如 SERVFAIL/REFUSED）
     * 时切备用；NOERROR（含 NODATA 空应答）与 NXDOMAIN 是
     * 权威结论，直接采用不再问备用。主备都失败则查询失败，
     * 绝不回落明文/直连解析（fail closed）。
     *
     * 实现依据（sing-box 1.14，查 sing-box-src dns/router.go 与
     * docs/configuration/dns/rule_action.md）：DNS 无原生
     * server failover 字段；真机制是 evaluate（先查主并保存
     * 应答）+ match_response/response_rcode 规则 respond，
     * 不匹配时落到后面的 route 备用规则。evaluate 传输错误
     * 时保存的应答为空，respond 规则不匹配，自然落备用。
     */
    fun dnsUseBackup(primaryError: Boolean, primaryRcode: String?): Boolean {
        if (primaryError) return true
        return when (primaryRcode?.uppercase()) {
            "NOERROR", "NXDOMAIN" -> false
            else -> true
        }
    }

    /**
     * 谷歌系强制走节点（分流/自动时 DNS 远程解析 + 路由走
     * 本侧节点）的域名后缀子集。取舍：只收商店下载/登录/
     * 视频播放真正会用且可能被 geosite-cn/geoip-cn 误判
     * 国内的域名（google.com 覆盖 play/dl/mail 等子域）；
     * 不收 doubleclick/googlesyndication/google-analytics
     * 等广告统计域名（广告拦截本就拦、走直连也无害），
     * 不收 google.cn（国内域名本就该直连）。
     */
    val GOOGLE_FORCE_SUFFIXES: List<String> = listOf(
        "google.com",
        "googleapis.com",
        "gstatic.com",
        "googleusercontent.com",
        "gvt1.com",
        "gvt2.com",
        "youtube.com",
        "ytimg.com",
        "googlevideo.com",
        "ggpht.com",
    )

    // ------------------------------------------------ 系统侧嗅探

    /**
     * 系统侧（TUN）嗅探协议子集：只嗅 tls/http 拿域名做
     * geosite 分流。UDP 443 已被 reject 逼回退 TCP，嗅 quic
     * 纯浪费；dns 已 hijack-dns；其余协议对域名分流无帮助，
     * 不嗅省延迟。浏览器侧不加 sniff（v0.4.8 已证明有害：
     * SOCKS 域名本就原样进 outbound，嗅探只增握手风险）。
     */
    val SYSTEM_SNIFFERS: List<String> = listOf("tls", "http")

    /** 嗅探等待上限（内核默认同为 300ms，写死防版本漂移）。 */
    const val SYSTEM_SNIFF_TIMEOUT = "300ms"

    // ------------------------------------------------ 规则集更新

    /** 规则集文件名（filesDir/ruleset/ 下，更新与内置同名）。 */
    const val RULESET_GEOSITE_CN_FILE = "geosite-cn.srs"
    const val RULESET_GEOIP_CN_FILE = "geoip-cn.srs"
    val RULESET_FILES: List<String> =
        listOf(RULESET_GEOSITE_CN_FILE, RULESET_GEOIP_CN_FILE)

    /**
     * 规则集官方来源（SagerNet sing-geosite / sing-geoip 的
     * GitHub Release 资产）。凭已知命名写，需真机/真网验证
     * 资产名与可达性后再依赖；下载走 appRoute（经内核），
     * 校验通过才原子替换进 filesDir/ruleset。
     */
    const val RULESET_GEOSITE_CN_URL =
        "https://github.com/SagerNet/sing-geosite/releases/latest/download/geosite-cn.srs"
    const val RULESET_GEOIP_CN_URL =
        "https://github.com/SagerNet/sing-geoip/releases/latest/download/geoip-cn.srs"

    /** 版本日期记录：SharedPreferences 名与 key（UI 下载后写）。 */
    const val RULESET_META_PREFS = "ruleset-meta"
    const val RULESET_META_GEOSITE_DATE = "geositeDate"
    const val RULESET_META_GEOIP_DATE = "geoipDate"
    const val RULESET_META_UPDATED_AT = "updatedAt"

    /** 规则集超过这么多天没更新视为过期（提示/自动查新）。 */
    const val RULESET_MAX_AGE_DAYS = 7L

    /**
     * .srs 文件头快速校验：存在性/大小由调用方查文件，这里查
     * 魔数 "SRS" + 版本字节（sing-box-src common/srs/binary.go：
     * MagicBytes=SRS，版本 1..5，之后是 zlib 流）+ zlib 头
     * 校验和。返回 null 表示头合法，否则中文原因。
     * [header] 至少前 6 字节，[fileSize] 为文件总大小。
     */
    fun validateRuleSetHeader(header: ByteArray, fileSize: Long): String? {
        if (fileSize <= 0) return "规则集文件为空"
        if (header.size < 6) return "规则集文件太小"
        if (header[0] != 'S'.code.toByte() ||
            header[1] != 'R'.code.toByte() ||
            header[2] != 'S'.code.toByte()
        ) {
            return "不是 sing-box 规则集文件（魔数不对）"
        }
        val version = header[3].toInt() and 0xFF
        if (version < 1 || version > 5) {
            return "规则集版本 $version 不受当前内核支持"
        }
        val cmf = header[4].toInt() and 0xFF
        val flg = header[5].toInt() and 0xFF
        if ((cmf and 0x0F) != 8 || (cmf * 256 + flg) % 31 != 0) {
            return "规则集压缩流损坏"
        }
        return null
    }

    /**
     * .srs 全量校验（下载落盘前用）：头校验 + zlib 流能完整
     * 解压到结尾（截断/中途损坏都拦下），解压上限防 zip 炸弹
     * 式异常文件。返回 null 表示可用，否则中文原因。
     */
    fun validateRuleSetBytes(bytes: ByteArray): String? {
        validateRuleSetHeader(bytes, bytes.size.toLong())?.let { return it }
        val inflater = Inflater()
        return try {
            inflater.setInput(bytes, 4, bytes.size - 4)
            val buffer = ByteArray(8192)
            var total = 0L
            while (!inflater.finished()) {
                val read = inflater.inflate(buffer)
                if (read == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        return "规则集文件不完整（下载截断）"
                    }
                }
                total += read
                if (total > MAX_RULESET_INFLATED_BYTES) {
                    return "规则集解压后异常过大"
                }
            }
            if (total == 0L) "规则集内容为空" else null
        } catch (e: Exception) {
            "规则集文件损坏：${e.message ?: e.javaClass.simpleName}"
        } finally {
            inflater.end()
        }
    }

    private const val MAX_RULESET_INFLATED_BYTES = 64L * 1024 * 1024

    /**
     * 解析规则集版本日期为 epoch 天（UTC 粗算，只比大小）：
     * 支持 "2026-12-13"、"20261213"、epoch 毫秒数字串；
     * 解析不了返回 null。
     */
    fun parseRuleSetDate(text: String?): Long? {
        val value = text?.trim().orEmpty()
        if (value.isEmpty()) return null
        val digits = value.filter { it.isDigit() }
        return when {
            value.matches(Regex("""\d{4}-\d{2}-\d{2}.*""")) &&
                digits.length >= 8 -> epochDay(
                digits.substring(0, 4).toInt(),
                digits.substring(4, 6).toInt(),
                digits.substring(6, 8).toInt(),
            )
            value.matches(Regex("""\d{8}""")) -> epochDay(
                value.substring(0, 4).toInt(),
                value.substring(4, 6).toInt(),
                value.substring(6, 8).toInt(),
            )
            value.matches(Regex("""\d{12,}""")) ->
                value.toLong() / 86_400_000L
            else -> null
        }
    }

    /** 民用日期转 epoch 天（Howard Hinnant 算法，不依赖时区）。 */
    private fun epochDay(year: Int, month: Int, day: Int): Long? {
        if (month !in 1..12 || day !in 1..31) return null
        val y = if (month <= 2) year - 1 else year
        val era = Math.floorDiv(y, 400)
        val yoe = y - era * 400
        val mp = (month + 9) % 12
        val doy = (153 * mp + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }

    /** 本地版本日期是否比远端旧（任一解析不了返回 null 不乱判）。 */
    fun ruleSetDateOlder(localDate: String?, remoteDate: String?): Boolean? {
        val local = parseRuleSetDate(localDate) ?: return null
        val remote = parseRuleSetDate(remoteDate) ?: return null
        return local < remote
    }

    /** 距上次更新是否过期（从未更新视为过期）。 */
    fun isRuleSetStale(
        updatedAtMs: Long,
        nowMs: Long,
        maxAgeDays: Long = RULESET_MAX_AGE_DAYS,
    ): Boolean {
        if (updatedAtMs <= 0) return true
        return nowMs - updatedAtMs >= maxAgeDays * 86_400_000L
    }

    /**
     * 是否该查/下新规则集：从未更新、已过期、或已知远端
     * 日期更新，任一成立即该更新。
     */
    fun shouldUpdateRuleSet(
        localDate: String?,
        remoteDate: String?,
        updatedAtMs: Long,
        nowMs: Long,
    ): Boolean =
        isRuleSetStale(updatedAtMs, nowMs) ||
            ruleSetDateOlder(localDate, remoteDate) == true

    // ------------------------------------------------ 内核切换计划

    /**
     * 切换方式判定。证据（查 sing-box-src 与 libbox.aar）：
     * - libbox CommandServer 只有 startOrReloadService /
     *   closeService，无增量改出站 API；daemon
     *   StartedService.StartOrReloadService 会先 Close 旧
     *   实例再建新实例——不是不断连的真热切，存量连接仍断。
     * - Clash API PUT /configs 在 sing-box 是空实现
     *   （experimental/clashapi/configs.go updateConfigs
     *   直接 NoContent），PATCH 只能改 clash mode。
     * - selector 出站 + Clash PUT /proxies 能热切节点，但要
     *   预载全部节点、链式 detour 无法动态改、WG endpoint
     *   不在 outbound 表，本版不做（架构级改动另议）。
     * 因此可做的优化：配置未变跳过重启；入站结构不变时
     * 复用同一 CommandServer 走 startOrReloadService
     * （省 CommandServer 重建、mixed/Clash 端口与账密稳定，
     * 失败回退全量重启）；入站增减（系统开关）全量重启。
     */
    enum class SwitchPlan {
        /** 新旧配置逐字相同且内核在跑：不重启。 */
        SKIP_UNCHANGED,

        /** 入站结构相同：同 CommandServer reload，失败回退全量。 */
        RELOAD_SAME_INBOUNDS,

        /** 入站增减或内核没在跑：停旧建新全量重启。 */
        FULL_RESTART,
    }

    fun switchPlan(
        coreRunning: Boolean,
        oldConfig: String?,
        newConfig: String,
        oldBrowserInbound: Boolean,
        oldSystemInbound: Boolean,
        newBrowserInbound: Boolean,
        newSystemInbound: Boolean,
    ): SwitchPlan {
        if (!coreRunning || oldConfig == null) return SwitchPlan.FULL_RESTART
        if (oldConfig == newConfig) return SwitchPlan.SKIP_UNCHANGED
        return if (oldBrowserInbound == newBrowserInbound &&
            oldSystemInbound == newSystemInbound
        ) {
            SwitchPlan.RELOAD_SAME_INBOUNDS
        } else {
            SwitchPlan.FULL_RESTART
        }
    }

    // ------------------------------------------------ 节点健康状态机

    enum class HealthState { UNKNOWN, OK, DOWN }

    /** 一侧健康快照（不可变，UI 直接读）。 */
    data class HealthSnapshot(
        val state: HealthState = HealthState.UNKNOWN,
        val consecutiveFailures: Int = 0,
        val lastLatencyMs: Long? = null,
        val lastCheckedAtMs: Long = 0L,
        val lastSuccessAtMs: Long = 0L,
    ) {
        /** UI 提示文案：只有确诊不通才提示，其余不打扰。 */
        val hintText: String?
            get() = if (state == HealthState.DOWN) "节点不通" else null
    }

    /** 连续测速失败达到此数判定节点不通（单次失败可能抖动）。 */
    const val HEALTH_FAILURE_THRESHOLD = 2

    /** 不通状态下自动重测的最小间隔（防频繁测速耗电/打节点）。 */
    const val HEALTH_RETEST_MIN_INTERVAL_MS = 30_000L

    /**
     * 一次延迟测速结果推进健康状态：测通（latencyMs 非空）
     * 立即 OK 并清失败计数；测不通累计失败，达到阈值转
     * DOWN，未达阈值保持原状态（OK 不因单次抖动翻脸，
     * UNKNOWN 保持未知不误报）。
     */
    fun healthAfterResult(
        previous: HealthSnapshot,
        latencyMs: Long?,
        nowMs: Long,
        threshold: Int = HEALTH_FAILURE_THRESHOLD,
    ): HealthSnapshot = if (latencyMs != null) {
        HealthSnapshot(
            state = HealthState.OK,
            consecutiveFailures = 0,
            lastLatencyMs = latencyMs,
            lastCheckedAtMs = nowMs,
            lastSuccessAtMs = nowMs,
        )
    } else {
        val failures = previous.consecutiveFailures + 1
        previous.copy(
            state = if (failures >= threshold) {
                HealthState.DOWN
            } else {
                previous.state
            },
            consecutiveFailures = failures,
            lastLatencyMs = null,
            lastCheckedAtMs = nowMs,
        )
    }

    /**
     * 是否允许自动重测：从未测过可测；DOWN 后按最小间隔
     * 节流；其余状态由 UI 既有自动测速节奏决定（这里不拦）。
     * 手动点延迟数字不受此限（调用方不查本函数）。
     */
    fun shouldRetestHealth(
        snapshot: HealthSnapshot,
        nowMs: Long,
        minIntervalMs: Long = HEALTH_RETEST_MIN_INTERVAL_MS,
    ): Boolean {
        if (snapshot.lastCheckedAtMs <= 0) return true
        if (snapshot.state != HealthState.DOWN) return true
        return nowMs - snapshot.lastCheckedAtMs >= minIntervalMs
    }

    // ------------------------------------------------ 浏览器开关恢复

    /** 进程重开时浏览器开关的恢复决策。 */
    data class RestoreDecision(
        val browserEnabled: Boolean,
        /** 需要提示用户的原因（恢复被阻止时），null 不提示。 */
        val note: String? = null,
    )

    /**
     * 恢复判定：上次关着就关；上次开着但已无节点/自动模式
     * 选不齐时恢复为关并说明（不让 applyCore 每次启动报错、
     * 也不假装开着实际直连）；其余恢复为开。节点选择/模式/
     * 链式/系统开关本就持久化在 NodeStore，本函数只补
     * 浏览器开关这一缺口。
     */
    fun restoreDecision(
        persistedBrowserEnabled: Boolean,
        hasNode: Boolean,
        autoModeError: String?,
    ): RestoreDecision = when {
        !persistedBrowserEnabled -> RestoreDecision(false)
        !hasNode -> RestoreDecision(
            false,
            "浏览器代理上次开着，但现在没有节点，已恢复为关闭",
        )
        autoModeError != null -> RestoreDecision(
            false,
            "浏览器代理上次开着，但$autoModeError，已恢复为关闭",
        )
        else -> RestoreDecision(true)
    }

    /** 浏览器开关持久化 key（SharedPreferences "gecko"）。 */
    const val PREF_BROWSER_ENABLED = "browserEnabled"
}
