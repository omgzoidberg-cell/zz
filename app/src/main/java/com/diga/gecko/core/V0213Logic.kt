package com.diga.gecko.core

import java.io.InputStream
import java.io.OutputStream

/**
 * v0.2.13 纯逻辑：代理页三开关改正常尺寸 + 网页上传图片修复。
 *
 * 开关：v0.2.11 起底部三开关 setScaleX/Y(1.3) 放大，但 scale 只放大
 * 绘制、不占布局，三列每列约 1/3 屏宽，开关+延迟行本就紧，放大后
 * 视觉溢出列宽，系统开关左边顶出屏幕（v0.2.12 截图）。v0.2.13
 * 三开关与链式代理开关同尺寸（scale=1，轨道 52x32dp），页脚高度
 * 相应收小；实心轨道颜色不变（代理红/设置绿/关灰，V0212Logic）。
 *
 * 上传：Gecko FilePrompt.confirm(context, uris) 内部把 Uri 转成
 * 文件路径字符串交给页面（getFile -> IntentUtils.resolveContentUri
 * 查 _data 列）。现代安卓相册/文件选择器返回的 content Uri 多半
 * 查不到 _data（scoped storage），解析为 null，页面拿到空文件，
 * 表现为能选图、选完发送一直转圈；即使解析出 /storage 路径，
 * App 无存储权限时 Gecko 也读不了。修法：选中文件先经
 * ContentResolver 流复制到 App 缓存目录（保留原文件名与 MIME），
 * 再 confirm 缓存文件的 file Uri，getFile 直接返回路径、Gecko
 * 必能读。失败明确提示并记 [upload] 日志（mime/大小/成败）。
 */
object V0213Logic {

    // ------------------------------------------------ 开关尺寸

    /** 页脚三列总高度（dp）：开关行 + 名字行，固定高度不塌陷。 */
    const val PROXY_FOOTER_COLUMNS_DP = 76

    /** 开关+延迟行高度（dp）：正常尺寸开关 32dp 高，留呼吸边。 */
    const val PROXY_SWITCH_ROW_DP = 40

    /** 页脚灰条高度（dp，同 v0.2.11）。 */
    const val PROXY_FOOTER_BAR_DP = 8

    /** 页脚总高度（dp）= 灰条 + 三列区。 */
    fun proxyFooterHeightDp(): Int =
        PROXY_FOOTER_BAR_DP + PROXY_FOOTER_COLUMNS_DP

    /**
     * 开关缩放：三类开关全为 1（与链式代理开关一样大）。
     * 不再用 scale 放大——scale 不占布局、视觉溢出列宽顶出屏幕。
     */
    fun switchScale(kind: Int): Float = 1f

    /** 开关视觉宽度（dp）= 轨道宽 x scale，布局断言用。 */
    fun switchVisualWidthDp(kind: Int): Float =
        V0212Logic.TRACK_WIDTH_DP * switchScale(kind)

    /**
     * 一列最小宽度（dp）：开关视觉宽 + 延迟文案预留（约 44dp，
     * "178ms" 12sp + 内边距）+ 列内边距。360dp 屏三列每列 120dp，
     * 必须装得下不重叠不截断。
     */
    fun proxyColumnMinWidthDp(hasLatency: Boolean): Float =
        switchVisualWidthDp(V0212Logic.SWITCH_PROXY) +
            (if (hasLatency) 52f else 16f)

    // ------------------------------------------------ 上传文件

    /** 上传缓存子目录名（cacheDir 下）。 */
    const val UPLOAD_CACHE_DIR = "upload-cache"

    /** 上传缓存保留时长：超过 24h 的旧副本下次选文件时清理。 */
    const val UPLOAD_CACHE_STALE_MS = 24L * 60 * 60 * 1000

    /**
     * 过滤网页 accept 给的 mimeTypes：只保留合法 MIME 形态
     * （含斜杠，如 image 通配、image/png）；".jpg" 这类扩展名写法
     * 不是 MIME，塞进 EXTRA_MIME_TYPES 会让选择器过滤异常，丢弃。
     * 去重、保序、小写。
     */
    fun validMimeTypes(mimeTypes: Array<String>?): List<String> {
        if (mimeTypes == null) return emptyList()
        val out = LinkedHashSet<String>()
        for (raw in mimeTypes) {
            val m = raw.trim().lowercase()
            if (m.contains('/') && !m.startsWith(".") &&
                m.none { it.isWhitespace() }
            ) {
                out.add(m)
            }
        }
        return out.toList()
    }

    /**
     * 选择器 Intent 的 type：合法 MIME 全同类（如都 image 通配或
     * image/png+image/jpeg）时用 image 通配收窄；混合/为空用
     * 全通配再靠 EXTRA_MIME_TYPES 过滤。
     */
    fun intentTypeFor(validMimes: List<String>): String {
        if (validMimes.isEmpty()) return "*/*"
        val tops = validMimes.map { it.substringBefore('/') }.toSet()
        return if (tops.size == 1 && tops.first() != "*") {
            "${tops.first()}/*"
        } else {
            "*/*"
        }
    }

    /** MIME -> 扩展名（无点），未知给 bin。 */
    fun extensionForMime(mime: String?): String = when (
        mime?.trim()?.lowercase()?.substringBefore(';')
    ) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "image/heic" -> "heic"
        "image/heif" -> "heif"
        "image/bmp" -> "bmp"
        "image/svg+xml" -> "svg"
        "video/mp4" -> "mp4"
        "video/quicktime" -> "mov"
        "application/pdf" -> "pdf"
        "text/plain" -> "txt"
        else -> "bin"
    }

    /**
     * 缓存副本文件名：保留原文件名（页面 File.name 与原图一致），
     * 去掉路径分隔与危险字符；原名为空/无扩展名时按 MIME 补名
     * upload-<时间戳>.<ext>。同名冲突由调用方加序号。
     */
    fun sanitizeFileName(
        displayName: String?,
        mime: String?,
        timestampMs: Long,
    ): String {
        val base = displayName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            .orEmpty()
        val cleaned = base.map { c ->
            if (c.isLetterOrDigit() || c in "._-() ") c else '_'
        }.joinToString("").trim('.', ' ')
        if (cleaned.isEmpty()) {
            return "upload-$timestampMs.${extensionForMime(mime)}"
        }
        return if (cleaned.contains('.')) cleaned
        else "$cleaned.${extensionForMime(mime)}"
    }

    /** 同名冲突时在扩展名前加 -1/-2…，index 从 1 起。 */
    fun dedupeFileName(name: String, index: Int): String {
        if (index <= 0) return name
        val dot = name.lastIndexOf('.')
        return if (dot > 0) {
            name.substring(0, dot) + "-$index" + name.substring(dot)
        } else {
            "$name-$index"
        }
    }

    /**
     * 流复制（64KB 缓冲，大图不整载内存），返回复制字节数。
     * 调用方负责关流；读不到/写失败抛异常由调用方提示+记日志。
     */
    fun copyStream(input: InputStream, output: OutputStream): Long {
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            if (n > 0) {
                output.write(buf, 0, n)
                total += n
            }
        }
        output.flush()
        return total
    }

    /**
     * 上传自测页（本地文件加载）：file input 选图后用 FileReader
     * 真读一遍，显示每个文件的名字/大小/类型与读到的字节数。
     * 能显示即证明页面拿到了可读文件（旧路径解析为 null 时
     * 这里选完无文件或读 0 字节）。不联网、不上传。
     */
    fun uploadTestHtml(): String = """
        <!doctype html><html><head><meta charset="utf-8">
        <meta name="viewport" content="width=device-width,initial-scale=1">
        <title>上传自测</title></head>
        <body style="font-family:sans-serif;padding:20px;font-size:17px">
        <h2>上传自测</h2>
        <p>点下面选一张图片，能显示名字、大小、类型和读到的字节数，
        就说明网页能读到选中的文件。</p>
        <input id="f" type="file" accept="image/*" multiple>
        <pre id="out" style="white-space:pre-wrap"></pre>
        <script>
        document.getElementById('f').addEventListener('change', function(e){
          var out=document.getElementById('out'); out.textContent='';
          var files=e.target.files;
          if(!files||files.length===0){out.textContent='没有拿到文件';return;}
          Array.prototype.forEach.call(files,function(file){
            var line=file.name+' | '+file.size+' 字节 | '+(file.type||'未知类型');
            out.textContent+=line+'\n读取中…\n';
            var r=new FileReader();
            r.onload=function(){
              out.textContent+=file.name+' 读取成功：'+r.result.byteLength+' 字节\n';
            };
            r.onerror=function(){
              out.textContent+=file.name+' 读取失败\n';
            };
            r.readAsArrayBuffer(file);
          });
        });
        </script></body></html>
    """.trimIndent()

    // ------------------------------------------------ 下载暂停/继续

    /** 暂停状态（DownloadRecord.status 新值，持久化）。 */
    const val STATUS_PAUSED = "PAUSED"

    /** 点按动作：进行中暂停、已暂停继续、已完成打开、其余菜单。 */
    fun downloadTapAction(status: String, hasLocalUri: Boolean): String =
        when {
            status == "RUNNING" -> "暂停"
            status == STATUS_PAUSED -> "继续下载"
            status == "DONE" && hasLocalUri -> "打开"
            else -> "菜单"
        }

    /** 长按/⋯菜单：暂停/继续 + 取消 + 删除始终可达。 */
    fun downloadMenuActions(status: String, hasLocalUri: Boolean): List<String> =
        when {
            status == "RUNNING" -> listOf("暂停", "取消下载", "删除")
            status == STATUS_PAUSED -> listOf("继续下载", "取消下载", "删除")
            status == "DONE" && hasLocalUri -> listOf("打开", "删除")
            else -> listOf("删除")
        }

    fun canPause(status: String?): Boolean = status == "RUNNING"
    fun canResume(status: String?): Boolean = status == STATUS_PAUSED

    /** 进程被杀恢复：遗留 RUNNING 有已下载部分 -> 已暂停可继续，
     *  一点没下到 -> 失败已中断；PAUSED 原样保留。 */
    fun restoredStatus(status: String, downloadedBytes: Long): String =
        when {
            status == "RUNNING" && downloadedBytes > 0 -> STATUS_PAUSED
            status == "RUNNING" -> "FAILED"
            else -> status
        }

    /** Range 请求头值：bytes=<offset>-（offset<=0 不发 Range）。 */
    fun rangeHeader(offset: Long): String? =
        if (offset > 0) "bytes=$offset-" else null

    /** 解析 Content-Range: bytes start-end/total，
     *  返回 (start,total)，total 未知为 -1；解析失败 null。 */
    fun parseContentRange(header: String?): Pair<Long, Long>? {
        if (header.isNullOrBlank()) return null
        val m = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""")
            .find(header.trim().lowercase()) ?: return null
        val start = m.groupValues[1].toLongOrNull() ?: return null
        val total = m.groupValues[3].toLongOrNull() ?: -1L
        return start to total
    }

    enum class ResumeDecision { APPEND, RESTART, FAIL }

    /**
     * 继续下载判定：发了 Range 后
     * - 206 且 Content-Range 起点 == 已下载量 -> APPEND 真续传
     * - 200（服务器忽略 Range 给全文）-> RESTART 从头下（须提示）
     * - 206 但起点对不上 / 其他状态 -> FAIL，不拼错位文件
     * 没发 Range（offset=0）时 200 正常 APPEND（等价从头）。
     */
    fun resumeDecision(
        httpStatus: Int,
        contentRange: String?,
        offset: Long,
    ): ResumeDecision = when {
        offset <= 0L ->
            if (httpStatus in 200..299) ResumeDecision.APPEND
            else ResumeDecision.FAIL
        httpStatus == 206 -> {
            val parsed = parseContentRange(contentRange)
            if (parsed != null && parsed.first == offset) {
                ResumeDecision.APPEND
            } else {
                ResumeDecision.FAIL
            }
        }
        httpStatus == 200 -> ResumeDecision.RESTART
        else -> ResumeDecision.FAIL
    }

    /** 已暂停副标题：明确「已暂停」+ 进度 + 点按继续提示。 */
    fun pausedLabel(downloadedBytes: Long, totalBytes: Long): String {
        val done = DownloadSpeedLogic.formatBytes(downloadedBytes)
        return if (totalBytes > 0) {
            "已暂停 · $done / " +
                "${DownloadSpeedLogic.formatBytes(totalBytes)} · 点按继续"
        } else {
            "已暂停 · $done · 点按继续"
        }
    }
}
