package com.diga.gecko.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * 下载通知栏（v0.4.3）：下载中显示文件名、实时网速、已下载/总大小、
 * 剩余时间与进度条；完成/失败各一条。无通知权限时静默跳过
 * （不主动申请，权限由后台播放首次使用时请求）。
 */
object DownloadNotifier {

    private const val CHANNEL_ID = "downloads"

    private fun notificationId(downloadId: String): Int =
        0xD000 + (downloadId.hashCode() and 0x0FFF)

    private fun manager(context: Context): NotificationManager? {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return null
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        return manager
    }

    private fun contentIntent(context: Context): PendingIntent? {
        val intent = context.packageManager
            .getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 下载中进度通知；调用方节流（约每秒一次）。 */
    fun progress(
        context: Context,
        downloadId: String,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
    ) {
        val manager = manager(context) ?: return
        val text = DownloadSpeedLogic.progressLabel(
            downloadedBytes, totalBytes, speedBytesPerSec,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(fileName)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent(context))
        if (totalBytes > 0) {
            val percent = (downloadedBytes * 100 / totalBytes)
                .toInt().coerceIn(0, 100)
            builder.setProgress(100, percent, false)
        } else {
            builder.setProgress(0, 0, true)
        }
        runCatching { manager.notify(notificationId(downloadId), builder.build()) }
    }

    /** 已暂停通知：与列表一致显示「已暂停」+进度，不 ongoing。 */
    fun paused(
        context: Context,
        downloadId: String,
        fileName: String,
        downloadedBytes: Long,
        totalBytes: Long,
    ) {
        val manager = manager(context) ?: return
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(fileName)
            .setContentText(V0213Logic.pausedLabel(downloadedBytes, totalBytes))
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent(context))
        if (totalBytes > 0) {
            val percent = (downloadedBytes * 100 / totalBytes)
                .toInt().coerceIn(0, 100)
            builder.setProgress(100, percent, false)
        }
        runCatching { manager.notify(notificationId(downloadId), builder.build()) }
    }

    fun finished(context: Context, downloadId: String, fileName: String, ok: Boolean) {
        val manager = manager(context) ?: return
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(
                if (ok) {
                    android.R.drawable.stat_sys_download_done
                } else {
                    android.R.drawable.stat_notify_error
                },
            )
            .setContentTitle(fileName)
            .setContentText(if (ok) "下载完成" else "下载失败")
            .setAutoCancel(true)
            .setContentIntent(contentIntent(context))
        runCatching { manager.notify(notificationId(downloadId), builder.build()) }
    }

    fun cancel(context: Context, downloadId: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
            ?: return
        runCatching { manager.cancel(notificationId(downloadId)) }
    }
}
