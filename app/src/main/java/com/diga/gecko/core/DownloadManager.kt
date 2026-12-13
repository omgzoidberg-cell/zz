package com.diga.gecko.core

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 真正执行下载：经 [ProxyHttp] 按路由拉取（代理开走 SOCKS、关直连、
 * 内核未就绪直接失败，绝不直连回退）。
 *
 * v0.2.13 暂停/继续：下载先写 App 私有 partial 文件
 * （filesDir/download-partial/<id>.part，进程被杀也保留），
 * 完成才移入系统 Download 目录。暂停 = 置标志+关 socket 中断
 * 读取，partial 保留；继续 = 带 Range: bytes=<已下载>- 续传，
 * 服务器回 206 且起点对齐才追加，回 200 说明不支持 Range，
 * 如实通知并从头下，绝不把全文拼到半截文件后面。
 * 取消/删除由调用方删 partial。
 */
object DownloadManager {

    data class Result(
        val fileName: String,
        val localUri: String,
        val totalBytes: Long,
        val mimeType: String?,
        val etag: String? = null,
        val lastModified: String? = null,
    )

    /** 下载不完整（断流/长度不符）：partial 保留，可点继续重试。 */
    class IncompleteException(
        val downloadedBytes: Long,
        val totalBytes: Long,
        message: String,
    ) : IOException(message)

    /** 用户暂停（非失败）：partial 已保留，可继续。 */
    class PausedException(val downloadedBytes: Long) :
        IOException("下载已暂停")

    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val activeSockets = ConcurrentHashMap<String, Socket>()

    // v0.2.17 状态机加锁：同一 id 同时只允许一个下载线程写 partial，
    // 暂停后立刻点继续不会双线程同写拼坏文件
    private val activeIds = ConcurrentHashMap.newKeySet<String>()

    fun isActive(id: String): Boolean = id in activeIds

    /** 开始/继续前同步清暂停/取消标志（防线程启动竞态吞掉暂停）。 */
    fun clearFlags(id: String) {
        pauseFlags[id] = AtomicBoolean(false)
        cancelFlags[id] = AtomicBoolean(false)
    }

    fun cancel(id: String) {
        // 下载线程还没跑起来时先把取消标记建好，避免竞态下取消丢失
        cancelFlags.computeIfAbsent(id) { AtomicBoolean(false) }.set(true)
        runCatching { activeSockets[id]?.close() }
    }

    /** 暂停：置标志并关 socket 打断阻塞读，线程抛 [PausedException]。 */
    fun pause(id: String) {
        pauseFlags.computeIfAbsent(id) { AtomicBoolean(false) }.set(true)
        runCatching { activeSockets[id]?.close() }
    }

    private fun isCancelled(id: String): Boolean =
        cancelFlags[id]?.get() == true

    private fun isPaused(id: String): Boolean =
        pauseFlags[id]?.get() == true

    /** partial 文件位置（按 id 确定，重启后同一路径恢复）。 */
    fun partialFile(context: Context, id: String): File {
        val dir = File(context.filesDir, "download-partial")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$id.part")
    }

    /**
     * 阻塞下载，放 IO 线程。[resumeFrom] >0 时带 Range 续传
     * （partial 已有该字节数）+ If-Range 版本校验；服务器回
     * 200 说明不支持 Range 或源文件已变化，经 [onNotice] 如实
     * 通知并从头下。响应 ETag/Last-Modified/总长与保存值不符
     * 时不追加、重新从头请求，绝不拼坏文件。收尾校验总长，
     * 断流/长度不符抛 [IncompleteException] 不标完成。
     * [onValidators] 回报本次响应版本标识供持久化。
     * 暂停抛 [PausedException] 且保留 partial；取消/失败抛异常，
     * partial 是否删除由调用方决定（失败保留可重试续传）。
     */
    @Throws(IOException::class)
    fun download(
        context: Context,
        id: String,
        url: String,
        route: ProxyRoute,
        userAgent: String?,
        cookie: String?,
        referer: String?,
        suggestedMime: String?,
        resumeFrom: Long = 0,
        expectedEtag: String? = null,
        expectedLastModified: String? = null,
        expectedTotal: Long = -1,
        onNotice: (String) -> Unit = {},
        onValidators: (etag: String?, lastModified: String?) -> Unit = { _, _ -> },
        onProgress: (downloaded: Long, total: Long, fileName: String) -> Unit,
    ): Result {
        check(activeIds.add(id)) { "下载已在进行，请稍候" }
        cancelFlags.computeIfAbsent(id) { AtomicBoolean(false) }
        pauseFlags.computeIfAbsent(id) { AtomicBoolean(false) }
        val partial = partialFile(context, id)
        try {
            if (route is ProxyRoute.Blocked) {
                throw IllegalStateException(route.reason)
            }
            if (isCancelled(id)) throw IOException("下载已取消")
            var downloaded = if (resumeFrom > 0 && partial.exists()) {
                partial.length()
            } else {
                0L
            }
            var storedEtag = expectedEtag
            var storedModified = expectedLastModified
            var storedTotal = expectedTotal
            // 最多两轮：续传发现源文件变化时第二轮从头下
            for (attempt in 0..1) {
                val range = V0213Logic.rangeHeader(downloaded)
                val ifRange = if (range != null) {
                    V0217Logic.ifRangeHeader(storedEtag, storedModified)
                } else {
                    null
                }
                val headers = mutableMapOf<String, String>()
                if (range != null) headers["Range"] = range
                if (ifRange != null) headers["If-Range"] = ifRange
                val resp = ProxyHttp.openGet(
                    url = url,
                    route = route,
                    userAgent = userAgent,
                    cookie = cookie,
                    referer = referer,
                    extraHeaders = headers,
                    onSocket = { socket ->
                        if (socket == null) activeSockets.remove(id)
                        else activeSockets[id] = socket
                    },
                )
                try {
                    val mime = resp.contentType?.substringBefore(';')?.trim()
                        ?.takeIf { it.isNotBlank() } ?: suggestedMime
                    val fileName = DownloadLogic.guessFileName(
                        resp.finalUrl, resp.contentDisposition, mime,
                    )
                    // 长按下载不带 Cookie：下到登录页明确失败不保存冒充
                    if (V0217Logic.looksLikeLoginPage(
                            resp.finalUrl, resp.contentType,
                            suggestedMime, fileName,
                        )
                    ) {
                        throw IOException(
                            "可能需要登录，已下到登录页，未保存；" +
                                "请在网页里点下载链接",
                        )
                    }
                    val gzip = resp.headers["content-encoding"]
                        ?.any { it.contains("gzip", true) } == true
                    val respEtag = resp.headers["etag"]?.firstOrNull()
                    val respModified =
                        resp.headers["last-modified"]?.firstOrNull()
                    val decision = V0213Logic.resumeDecision(
                        resp.status,
                        resp.headers["content-range"]?.firstOrNull(),
                        downloaded,
                    )
                    var append = false
                    var total = -1L
                    when (decision) {
                        V0213Logic.ResumeDecision.APPEND -> {
                            val rangeTotal = V0213Logic.parseContentRange(
                                resp.headers["content-range"]?.firstOrNull(),
                            )?.second ?: -1L
                            total = when {
                                rangeTotal > 0 -> rangeTotal
                                resp.contentLength >= 0 && !gzip ->
                                    downloaded + resp.contentLength
                                else -> -1L
                            }
                            // 版本校验：206 但源文件已变化（服务器忽略
                            // If-Range）-> 不追加，关响应从头重下
                            if (downloaded > 0 &&
                                V0217Logic.validatorDecision(
                                    storedEtag, respEtag,
                                    storedModified, respModified,
                                    storedTotal, total,
                                ) == V0217Logic.ValidatorDecision
                                    .RESTART_CHANGED
                            ) {
                                if (attempt == 0) {
                                    onNotice("源文件已变化，已从头下载")
                                    downloaded = 0
                                    storedEtag = respEtag
                                    storedModified = respModified
                                    storedTotal = -1
                                    continue
                                }
                                throw IOException(
                                    "源文件已变化，续传已停止，请重新下载",
                                )
                            }
                            append = downloaded > 0
                        }
                        V0213Logic.ResumeDecision.RESTART -> {
                            onNotice(
                                if (ifRange != null) {
                                    "源文件已变化，已从头下载"
                                } else {
                                    "服务器不支持断点续传，已从头下载"
                                },
                            )
                            downloaded = 0
                            total = if (gzip) -1 else resp.contentLength
                        }
                        V0213Logic.ResumeDecision.FAIL -> throw IOException(
                            "续传失败：服务器返回 HTTP ${resp.status}，" +
                                "已保留已下载部分",
                        )
                    }
                    onValidators(respEtag, respModified)
                    onProgress(downloaded, total, fileName)
                    FileOutputStream(partial, append).use { out ->
                        var lastReport = 0L
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (isPaused(id)) {
                                throw PausedException(downloaded)
                            }
                            if (isCancelled(id)) {
                                throw IOException("下载已取消")
                            }
                            val read = try {
                                resp.body.read(buffer)
                            } catch (e: Exception) {
                                if (isPaused(id)) {
                                    throw PausedException(downloaded)
                                }
                                if (isCancelled(id)) {
                                    throw IOException("下载已取消")
                                }
                                // 截断/断流：有已下载部分转不完整可续传
                                if (downloaded > 0 && total > 0 &&
                                    downloaded < total
                                ) {
                                    throw IncompleteException(
                                        downloaded, total,
                                        V0217Logic.incompleteError(
                                            downloaded, total,
                                        ) ?: "下载不完整，可点继续重试",
                                    )
                                }
                                throw e
                            }
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReport >= 300) {
                                lastReport = now
                                onProgress(downloaded, total, fileName)
                            }
                        }
                        out.flush()
                        runCatching { out.fd.sync() }
                    }
                    if (isPaused(id)) throw PausedException(downloaded)
                    if (isCancelled(id)) throw IOException("下载已取消")
                    // 完整性收尾：长度不符不标完成，保留 partial 可续
                    V0217Logic.incompleteError(downloaded, total)?.let {
                        throw IncompleteException(downloaded, total, it)
                    }
                    val finalName = DownloadLogic.uniqueFileName(
                        fileName, existingDownloadNames(context),
                    )
                    val uri = movePartialToDownloads(
                        context, partial, finalName, mime,
                    )
                    onProgress(
                        downloaded,
                        if (total >= 0) total else downloaded,
                        finalName,
                    )
                    return Result(
                        finalName, uri, downloaded, mime,
                        respEtag, respModified,
                    )
                } finally {
                    resp.close()
                }
            }
            throw IOException("下载失败，请重试")
        } finally {
            activeIds.remove(id)
            cancelFlags.remove(id)
            pauseFlags.remove(id)
            activeSockets.remove(id)
        }
    }

    /**
     * 把已下完的 partial 移入系统 Download 目录（完成时才可见，
     * 暂停/失败的半成品不污染 Download）。Android 10+ 走
     * MediaStore.Downloads IS_PENDING 流程；更低版本写公共目录，
     * 写不了退回应用外部目录。成功后删 partial。
     */
    fun movePartialToDownloads(
        context: Context,
        partial: File,
        fileName: String,
        mime: String?,
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                if (!mime.isNullOrBlank()) {
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                }
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS,
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values,
            ) ?: throw IOException("无法在 Download 目录创建文件")
            try {
                val out = resolver.openOutputStream(uri)
                    ?: throw IOException("无法打开下载文件")
                out.use { o ->
                    partial.inputStream().use { input ->
                        V0213Logic.copyStream(input, o)
                    }
                }
                val done = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            partial.delete()
            return uri.toString()
        }
        val publicDir = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS,
        )
        val dir = if (runCatching {
                publicDir.mkdirs(); publicDir.canWrite()
            }.getOrDefault(false)
        ) {
            publicDir
        } else {
            File(
                context.getExternalFilesDir(null),
                Environment.DIRECTORY_DOWNLOADS,
            ).apply { mkdirs() }
        }
        val file = File(dir, fileName)
        partial.inputStream().use { input ->
            file.outputStream().use { o ->
                V0213Logic.copyStream(input, o)
            }
        }
        partial.delete()
        return Uri.fromFile(file).toString()
    }

    private fun existingDownloadNames(context: Context): Set<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val dir = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS,
            )
            return runCatching { dir.list()?.toSet() ?: emptySet() }
                .getOrDefault(emptySet())
        }
        return runCatching {
            val names = mutableSetOf<String>()
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Downloads.DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                val idx = cursor.getColumnIndex(
                    MediaStore.Downloads.DISPLAY_NAME,
                )
                while (cursor.moveToNext()) {
                    if (idx >= 0) cursor.getString(idx)?.let { names += it }
                }
            }
            names
        }.getOrDefault(emptySet())
    }
}
