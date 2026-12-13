package com.diga.gecko.data

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap

/**
 * 数据文件安全落盘（v0.2.17 数据防丢）：串行队列由调用方保证
 * （单线程执行器/同步方法），这里保证单次写原子且有备份：
 *
 * - 先写 .tmp 并 fsync，再 rename 覆盖主文件，写一半进程被杀
 *   主文件仍是上一份完整数据；
 * - 覆盖前把当前主文件复制为 .bak（仅当它本身可解析时，
 *   损坏的主文件不许冲掉好备份）；
 * - 读取时主文件损坏自动回退 .bak 并把备份恢复回主文件，
 *   不再返回空数据后被下一次保存覆盖全丢。
 */
object SafeFiles {

    private val locks = ConcurrentHashMap<String, Any>()

    private fun lockFor(file: File): Any =
        locks.computeIfAbsent(file.absolutePath) { Any() }

    fun backupFile(file: File): File =
        File(file.parentFile, file.name + ".bak")

    /** 原子写文本（JSON 校验备份有效性）。失败抛异常由调用方记日志。 */
    fun writeAtomic(file: File, text: String) {
        synchronized(lockFor(file)) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(tmp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            // 备份当前主文件（可解析才备份，坏文件不冲好备份）
            if (file.exists()) {
                val current = runCatching { file.readText() }.getOrNull()
                if (current != null && isValidJson(current)) {
                    val bakTmp = File(
                        file.parentFile, file.name + ".bak.tmp",
                    )
                    FileOutputStream(bakTmp).use { out ->
                        out.write(current.toByteArray(Charsets.UTF_8))
                        out.flush()
                        runCatching { out.fd.sync() }
                    }
                    moveReplace(bakTmp, backupFile(file))
                }
            }
            moveReplace(tmp, file)
            syncDir(file.parentFile)
        }
    }

    /**
     * 读文本：主文件可解析直接返回；主文件缺失/损坏时回退备份
     * 并恢复主文件；都没有返回 null（真·首次启动）。
     */
    fun readWithBackup(file: File): String? {
        synchronized(lockFor(file)) {
            val main = runCatching {
                if (file.exists()) file.readText() else null
            }.getOrNull()
            if (main != null && isValidJson(main)) return main
            val bak = backupFile(file)
            val backup = runCatching {
                if (bak.exists()) bak.readText() else null
            }.getOrNull()
            if (backup != null && isValidJson(backup)) {
                // 恢复主文件，后续保存的备份基线是好数据
                runCatching {
                    file.parentFile?.mkdirs()
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(backup)
                    moveReplace(tmp, file)
                }
                return backup
            }
            // 主文件存在但损坏且无好备份：保留损坏文件不删，
            // 返回 null 让调用方用默认值；下次保存时坏文件不会
            // 被备份冲掉（writeAtomic 只备份可解析的主文件），
            // 但主文件会被新数据覆盖——这是无备份可救时的最后手段。
            return null
        }
    }

    fun isValidJson(text: String): Boolean =
        runCatching { JSONObject(text) }.isSuccess

    private fun moveReplace(from: File, to: File) {
        try {
            Files.move(
                from.toPath(), to.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (e: Exception) {
            // 个别文件系统不支持 ATOMIC_MOVE：退回普通移动/改名
            try {
                Files.move(
                    from.toPath(), to.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (e2: Exception) {
                to.delete()
                check(from.renameTo(to)) { "数据文件落盘失败：${to.name}" }
            }
        }
    }

    private fun syncDir(dir: File?) {
        if (dir == null) return
        runCatching {
            java.io.RandomAccessFile(dir, "r").use { it.fd.sync() }
        }
    }
}
