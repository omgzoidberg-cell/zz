package com.diga.gecko;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

/**
 * v0.2.22 BT 下载前台服务保活 + 进度通知。
 * 有运行/做种任务时由 MainActivity 启动，全部暂停/完成
 * 做种停止后停止。服务起不来只降级为无通知，不闪退。
 */
public class BtService extends Service {

    private static final String TAG = "BtService";
    private static final String CHANNEL = "bt-download";
    private static final int NOTIF_ID = 7003;
    public static final String EXTRA_OPEN_DOWNLOADS = "open_downloads";

    public static boolean start(Context context, String text) {
        try {
            Intent intent = new Intent(context, BtService.class)
                    .setAction("start").putExtra("text", text);
            context.startForegroundService(intent);
            return true;
        } catch (Throwable e) {
            Log.e(TAG, "[bt] start 失败（降级无通知）: "
                    + e.getMessage(), e);
            return false;
        }
    }

    public static void stop(Context context) {
        try {
            context.stopService(new Intent(context, BtService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String text = intent != null
                ? intent.getStringExtra("text") : null;
        if (text == null || text.isEmpty()) text = "BT 下载中";
        try {
            NotificationManager nm =
                    getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL, "BT 下载",
                        NotificationManager.IMPORTANCE_LOW);
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }
            Intent open = new Intent(this, MainActivity.class)
                    .putExtra(EXTRA_OPEN_DOWNLOADS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pending = PendingIntent.getActivity(
                    this, 7003, open,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            Notification notification = new NotificationCompat.Builder(
                    this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle("zz BT 下载")
                    .setContentText(text)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(pending)
                    .build();
            int type = Build.VERSION.SDK_INT >= 34
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0;
            ServiceCompat.startForeground(this, NOTIF_ID, notification, type);
        } catch (Throwable e) {
            Log.e(TAG, "[bt] startForeground 失败（降级）: "
                    + e.getMessage(), e);
            stopSelf();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
