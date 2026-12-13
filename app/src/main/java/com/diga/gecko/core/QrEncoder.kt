package com.diga.gecko.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * 离线二维码生成（v0.4.2 长按链接「显示二维码」用）。
 * 纯 Kotlin 实现，不联网、不依赖 ZXing：字节模式（UTF-8）、纠错等级 M、
 * 版本 1..10 自动选最小可用版本（M 级字节容量上限 213 字节），
 * 掩码按四条惩罚规则选优。超长内容返回 null，界面提示链接太长。
 * 算法按 QR 规范（ISO/IEC 18004）实现：Reed-Solomon 纠错、块交织、
 * 功能图形、格式/版本信息位。
 */
object QrEncoder {

    /** 生成结果：size×size 模块矩阵，true=黑。 */
    class QrMatrix(val size: Int, val modules: Array<BooleanArray>) {
        fun dark(x: Int, y: Int): Boolean = modules[y][x]
        val darkCount: Int get() = modules.sumOf { row -> row.count { it } }
    }

    private const val MIN_VERSION = 1
    private const val MAX_VERSION = 10

    // 纠错等级 M：每块纠错码字数、纠错块数（版本 1..10，下标 0 占位）
    private val ECC_PER_BLOCK_M = intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26)
    private val NUM_BLOCKS_M = intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5)
    private val ALIGNMENT_CENTERS = arrayOf(
        intArrayOf(),
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50),
    )

    /** 编码文本为二维码矩阵；内容超长（>213 字节）返回 null。 */
    fun encode(text: String): QrMatrix? {
        val data = text.toByteArray(Charsets.UTF_8)
        for (version in MIN_VERSION..MAX_VERSION) {
            val dataCodewords = dataCapacityCodewords(version)
            val lengthBits = if (version <= 9) 8 else 16
            if (4 + lengthBits + data.size * 8 <= dataCodewords * 8) {
                return encodeVersion(data, version)
            }
        }
        return null
    }

    /** 指定版本 M 级的数据码字容量。 */
    internal fun dataCapacityCodewords(version: Int): Int =
        rawDataModules(version) / 8 -
            ECC_PER_BLOCK_M[version] * NUM_BLOCKS_M[version]

    private fun rawDataModules(version: Int): Int {
        var result = (16 * version + 128) * version + 64
        if (version >= 2) {
            val numAlign = version / 7 + 2
            result -= (25 * numAlign - 10) * numAlign - 55
            if (version >= 7) result -= 36
        }
        return result
    }

    private fun encodeVersion(data: ByteArray, version: Int): QrMatrix {
        val dataCodewords = makeDataCodewords(data, version)
        val allCodewords = addEccAndInterleave(dataCodewords, version)
        val size = version * 4 + 17
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }
        drawFunctionPatterns(modules, isFunction, version)
        drawCodewords(modules, isFunction, allCodewords)
        // 八种掩码逐个试，惩罚分最低者胜
        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestModules: Array<BooleanArray>? = null
        for (mask in 0..7) {
            val trial = Array(size) { y -> modules[y].copyOf() }
            applyMask(trial, isFunction, mask)
            drawFormatBits(trial, isFunction, mask)
            val penalty = penaltyScore(trial)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestModules = trial
            }
        }
        check(bestMask in 0..7)
        return QrMatrix(size, bestModules!!)
    }

    /** 组装数据码字：模式位 + 长度 + 数据 + 终止符 + 填充。 */
    private fun makeDataCodewords(data: ByteArray, version: Int): IntArray {
        val capacityBits = dataCapacityCodewords(version) * 8
        val bits = ArrayList<Boolean>()
        fun appendBits(value: Int, length: Int) {
            for (i in length - 1 downTo 0) bits.add(((value ushr i) and 1) != 0)
        }
        appendBits(0b0100, 4) // 字节模式
        appendBits(data.size, if (version <= 9) 8 else 16)
        for (b in data) appendBits(b.toInt() and 0xFF, 8)
        // 终止符与字节对齐
        appendBits(0, minOf(4, capacityBits - bits.size))
        appendBits(0, (8 - bits.size % 8) % 8)
        // 交替填充字节 0xEC / 0x11
        var pad = 0xEC
        while (bits.size < capacityBits) {
            appendBits(pad, 8)
            pad = pad xor 0xEC xor 0x11
        }
        val result = IntArray(capacityBits / 8)
        for (i in bits.indices) {
            if (bits[i]) result[i / 8] = result[i / 8] or (1 shl (7 - i % 8))
        }
        return result
    }

    /** 分块算纠错码并交织数据/纠错码字。 */
    private fun addEccAndInterleave(data: IntArray, version: Int): IntArray {
        val numBlocks = NUM_BLOCKS_M[version]
        val eccPerBlock = ECC_PER_BLOCK_M[version]
        val rawCodewords = rawDataModules(version) / 8
        val numShortBlocks = numBlocks - rawCodewords % numBlocks
        val shortBlockLen = rawCodewords / numBlocks
        val divisor = reedSolomonDivisor(eccPerBlock)
        val blocks = ArrayList<IntArray>()
        var k = 0
        for (i in 0 until numBlocks) {
            val dataLen = shortBlockLen - eccPerBlock +
                (if (i >= numShortBlocks) 1 else 0)
            val blockData = data.copyOfRange(k, k + dataLen)
            k += dataLen
            val ecc = reedSolomonRemainder(blockData, divisor)
            blocks.add(blockData + ecc)
        }
        val result = IntArray(rawCodewords)
        var index = 0
        val maxDataLen = blocks.maxOf { it.size - eccPerBlock }
        for (i in 0 until maxDataLen) {
            for (block in blocks) {
                if (i < block.size - eccPerBlock) result[index++] = block[i]
            }
        }
        for (i in 0 until eccPerBlock) {
            for (block in blocks) {
                result[index++] = block[block.size - eccPerBlock + i]
            }
        }
        return result
    }

    // ------------------------------------------------------------ Reed-Solomon（GF(256)，本原多项式 0x11D）

    private fun gfMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            if (((y ushr i) and 1) != 0) z = z xor x
        }
        return z
    }

    private fun reedSolomonDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in result.indices) {
                result[j] = gfMultiply(result[j], root)
                if (j + 1 < result.size) result[j] = result[j] xor result[j + 1]
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    private fun reedSolomonRemainder(data: IntArray, divisor: IntArray): IntArray {
        val result = IntArray(divisor.size)
        for (b in data) {
            val factor = b xor result[0]
            System.arraycopy(result, 1, result, 0, result.size - 1)
            result[result.size - 1] = 0
            for (i in divisor.indices) {
                result[i] = result[i] xor gfMultiply(divisor[i], factor)
            }
        }
        return result
    }

    // ------------------------------------------------------------ 功能图形与数据放置

    private fun setFunction(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        x: Int,
        y: Int,
        dark: Boolean,
    ) {
        if (x in modules.indices && y in modules.indices) {
            modules[y][x] = dark
            isFunction[y][x] = true
        }
    }

    private fun drawFunctionPatterns(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        version: Int,
    ) {
        val size = modules.size
        // 时序图形
        for (i in 0 until size) {
            setFunction(modules, isFunction, 6, i, i % 2 == 0)
            setFunction(modules, isFunction, i, 6, i % 2 == 0)
        }
        // 三个定位图形（含分隔区）
        drawFinder(modules, isFunction, 3, 3)
        drawFinder(modules, isFunction, size - 4, 3)
        drawFinder(modules, isFunction, 3, size - 4)
        // 校正图形（避开定位图形三处）
        val centers = ALIGNMENT_CENTERS[version]
        for ((i, cy) in centers.withIndex()) {
            for ((j, cx) in centers.withIndex()) {
                if ((i == 0 && j == 0) ||
                    (i == 0 && j == centers.lastIndex) ||
                    (i == centers.lastIndex && j == 0)
                ) {
                    continue
                }
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        setFunction(
                            modules, isFunction, cx + dx, cy + dy,
                            max(abs(dx), abs(dy)) != 1,
                        )
                    }
                }
            }
        }
        // 格式信息占位（先画掩码 0 的，选优时重画）
        drawFormatBits(modules, isFunction, 0)
        // 版本信息（版本 ≥7）
        if (version >= 7) {
            var rem = version
            for (i in 0 until 12) {
                rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            }
            val bits = version shl 12 or rem
            for (i in 0 until 18) {
                val bit = ((bits ushr i) and 1) != 0
                setFunction(modules, isFunction, size - 11 + i % 3, i / 3, bit)
                setFunction(modules, isFunction, i / 3, size - 11 + i % 3, bit)
            }
        }
    }

    private fun drawFinder(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        cx: Int,
        cy: Int,
    ) {
        for (dy in -4..4) {
            for (dx in -4..4) {
                val dist = max(abs(dx), abs(dy))
                setFunction(
                    modules, isFunction, cx + dx, cy + dy,
                    dist != 2 && dist != 4,
                )
            }
        }
    }

    private fun drawFormatBits(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        mask: Int,
    ) {
        val size = modules.size
        // 纠错等级 M 的格式位为 00
        val data = mask
        var rem = data
        for (i in 0 until 10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val bits = (data shl 10 or rem) xor 0x5412
        fun bit(i: Int) = ((bits ushr i) and 1) != 0
        for (i in 0..5) setFunction(modules, isFunction, 8, i, bit(i))
        setFunction(modules, isFunction, 8, 7, bit(6))
        setFunction(modules, isFunction, 8, 8, bit(7))
        setFunction(modules, isFunction, 7, 8, bit(8))
        for (i in 9..14) setFunction(modules, isFunction, 14 - i, 8, bit(i))
        for (i in 0..7) setFunction(modules, isFunction, size - 1 - i, 8, bit(i))
        for (i in 8..14) {
            setFunction(modules, isFunction, 8, size - 15 + i, bit(i))
        }
        setFunction(modules, isFunction, 8, size - 8, true) // 暗模块
    }

    private fun drawCodewords(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        data: IntArray,
    ) {
        val size = modules.size
        var i = 0 // 位下标
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                for (j in 0..1) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    if (!isFunction[y][x]) {
                        var bit = false
                        if (i < data.size * 8) {
                            bit = ((data[i / 8] ushr (7 - i % 8)) and 1) != 0
                        }
                        modules[y][x] = bit
                        i++
                    }
                }
            }
            right -= 2
        }
    }

    private fun applyMask(
        modules: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        mask: Int,
    ) {
        val size = modules.size
        for (y in 0 until size) {
            for (x in 0 until size) {
                if (isFunction[y][x]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    else -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                }
                if (invert) modules[y][x] = !modules[y][x]
            }
        }
    }

    // ------------------------------------------------------------ 掩码惩罚评分

    private fun penaltyScore(modules: Array<BooleanArray>): Int {
        val size = modules.size
        var result = 0
        val history = IntArray(7)
        // 行：同色连续段 + 类定位图形
        for (y in 0 until size) {
            var runColor = false
            var runLength = 0
            history.fill(0)
            for (x in 0 until size) {
                if (modules[y][x] == runColor) {
                    runLength++
                    if (runLength == 5) result += 3 else if (runLength > 5) result++
                } else {
                    addHistory(runLength, history, size)
                    if (!runColor) result += countFinderPatterns(history) * 40
                    runColor = modules[y][x]
                    runLength = 1
                }
            }
            result += terminateAndCount(runColor, runLength, history, size) * 40
        }
        // 列：同上
        for (x in 0 until size) {
            var runColor = false
            var runLength = 0
            history.fill(0)
            for (y in 0 until size) {
                if (modules[y][x] == runColor) {
                    runLength++
                    if (runLength == 5) result += 3 else if (runLength > 5) result++
                } else {
                    addHistory(runLength, history, size)
                    if (!runColor) result += countFinderPatterns(history) * 40
                    runColor = modules[y][x]
                    runLength = 1
                }
            }
            result += terminateAndCount(runColor, runLength, history, size) * 40
        }
        // 2×2 同色块
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val color = modules[y][x]
                if (color == modules[y][x + 1] &&
                    color == modules[y + 1][x] &&
                    color == modules[y + 1][x + 1]
                ) {
                    result += 3
                }
            }
        }
        // 黑模块比例偏离 50%
        val dark = modules.sumOf { row -> row.count { it } }
        val total = size * size
        val k = ceil(abs(dark * 20L - total * 10L).toDouble() / total).toInt() - 1
        result += k * 10
        return result
    }

    private fun addHistory(run: Int, history: IntArray, size: Int) {
        var value = run
        if (history[0] == 0) value += size // 起始侧的白色边框
        System.arraycopy(history, 0, history, 1, history.size - 1)
        history[0] = value
    }

    private fun countFinderPatterns(history: IntArray): Int {
        val n = history[1]
        val core = n > 0 && history[2] == n && history[3] == n * 3 &&
            history[4] == n && history[5] == n
        return (if (core && history[0] >= n * 4 && history[6] >= n) 1 else 0) +
            (if (core && history[6] >= n * 4 && history[0] >= n) 1 else 0)
    }

    private fun terminateAndCount(
        runColor: Boolean,
        runLength: Int,
        history: IntArray,
        size: Int,
    ): Int {
        var length = runLength
        if (runColor) {
            addHistory(length, history, size)
            length = 0
        }
        length += size // 结束侧的白色边框
        addHistory(length, history, size)
        return countFinderPatterns(history)
    }
}
