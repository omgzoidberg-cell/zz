package com.diga.gecko.core

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 真正执行下载：经 [ProxyHttp] 按路由拉取（代理开走 SOCKS、关直连、
 * 内核未就绪直接失败，绝不直连回退），写入系统 Download 目录。
 * Android 10+ 走 MediaStore.Downloads（IS_PENDING 流程，免存储权限）；
 * 更低版本写公共 Download 目录，写不了时退回应用外部目录。
 */
object DownloadManager {

    data class Result(
        val fileName: String,
        val localUri: String,
        val totalBytes: Long,
        val mimeType: String?,
    )

    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val activeSockets = ConcurrentHashMap<String, Socket>()

    fun cancel(id: String) {
        // 下载线程还没跑起来时先把取消标记建好，避免竞态下取消丢失
        cancelFlags.computeIfAbsent(id) { AtomicBoolean(false) }.set(true)
        runCatching { activeSockets[id]?.close() }
    }

    private fun isCancelled(id: String): Boolean = cancelFlags[id]?.get() == true

    /**
     * 阻塞下载，放 IO 线程。[onProgress] 回调 (已下载, 总大小或 -1, 文件名)，
     * 文件名在拿到响应头后才确定（Content-Disposition 优先）。
     * 取消或失败抛异常，并清理已写入的半成品。
     */
    fun download(
        context: Context,
        id: String,
        url: String,
        route: ProxyRoute,
        userAgent: String?,
        cookie: String?,
        referer: String?,
        suggestedMime: String?,
        onProgress: (downloaded: Long, total: Long, fileName: String) -> Unit,
    ): Result {
        cancelFlags.computeIfAbsent(id) { AtomicBoolean(false) }
        var response: ProxyHttp.Response? = null
        var sink: Sink? = null
        try {
            if (route is ProxyRoute.Blocked) throw IllegalStateException(route.reason)
            if (isCancelled(id)) throw IOException("下载已取消")
            val resp = ProxyHttp.openGet(
                url = url,
                route = route,
                userAgent = userAgent,
                cookie = cookie,
                referer = referer,
                onSocket = { socket ->
                    if (socket == null) activeSockets.remove(id)
                    else activeSockets[id] = socket
                },
            )
            response = resp
            val mime = resp.contentType?.substringBefore(';')?.trim()
                ?.takeIf { it.isNotBlank() } ?: suggestedMime
            val guessed = DownloadLogic.guessFileName(
                resp.finalUrl, resp.contentDisposition, mime,
            )
            val fileName = DownloadLogic.uniqueFileName(
                guessed, existingDownloadNames(context),
            )
            val gzip = resp.headers["content-encoding"]
                ?.any { it.contains("gzip", true) } == true
            val total = if (gzip) -1 else resp.contentLength
            onProgress(0, total, fileName)

            val opened = openSink(context, fileName, mime)
            sink = opened
            var downloaded = 0L
            var lastReport = 0L
            val buffer = ByteArray(64 * 1024)
            while (true) {
                if (isCancelled(id)) throw IOException("下载已取消")
                val read = resp.body.read(buffer)
                if (read < 0) break
                opened.stream.write(buffer, 0, read)
                downloaded += read
                val now = System.currentTimeMillis()
                if (now - lastReport >= 300) {
                    lastReport = now
                    onProgress(downloaded, total, fileName)
                }
            }
            if (isCancelled(id)) throw IOException("下载已取消")
            opened.stream.flush()
            val uri = opened.finish()
            onProgress(downloaded, if (total >= 0) total else downloaded, fileName)
            return Result(fileName, uri, downloaded, mime)
        } catch (e: Exception) {
            runCatching { sink?.abort() }
            throw e
        } finally {
            response?.close()
            cancelFlags.remove(id)
            activeSockets.remove(id)
        }
    }

    private class Sink(
        val stream: OutputStream,
        private val finishAction: () -> String,
        private val abortAction: () -> Unit,
    ) {
        fun finish(): String {
            stream.close()
            return finishAction()
        }

        fun abort() {
            runCatching { stream.close() }
            abortAction()
        }
    }

    private fun openSink(context: Context, fileName: String, mime: String?): Sink {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                if (!mime.isNullOrBlank()) put(MediaStore.Downloads.MIME_TYPE, mime)
                put(
                    MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS,
                )
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法在 Download 目录创建文件")
            val stream = resolver.openOutputStream(uri)
                ?: run {
                    resolver.delete(uri, null, null)
                    throw IOException("无法打开下载文件")
                }
            return Sink(
                stream = stream,
                finishAction = {
                    val done = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    resolver.update(uri, done, null, null)
                    uri.toString()
                },
                abortAction = { runCatching { resolver.delete(uri, null, null) } },
            )
        }
        // Android 9 及以下：公共 Download 目录（需存储权限），写不了退回应用外部目录
        val publicDir = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOWNLOADS,
        )
        val dir = if (runCatching { publicDir.mkdirs(); publicDir.canWrite() }
                .getOrDefault(false)
        ) {
            publicDir
        } else {
            File(context.getExternalFilesDir(null), Environment.DIRECTORY_DOWNLOADS)
                .apply { mkdirs() }
        }
        val file = File(dir, fileName)
        return Sink(
            stream = file.outputStream(),
            finishAction = { Uri.fromFile(file).toString() },
            abortAction = { runCatching { file.delete() } },
        )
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
                val idx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (idx >= 0) cursor.getString(idx)?.let { names += it }
                }
            }
            names
        }.getOrDefault(emptySet())
    }
}
