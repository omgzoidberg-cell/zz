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

import com.diga.gecko.core.V0221Logic;

/**
 * v0.2.21：仅浏览器代理状态栏连接通知 + 前台服务保活。
 * 范围为「仅浏览器」且内核连接时由 MainActivity 启动，
 * 关代理/切全局系统/设置关通知时停止；全局系统已有 VPN
 * 通知不重复。点通知进代理页。服务起不来只降级为无通知，
 * 绝不闪退（同 MediaPlaybackService 的降级策略）。
 */
public class BrowserProxyService extends Service {

    private static final String TAG = "BrowserProxy";
    private static final String CHANNEL = "browser-proxy";
    private static final int NOTIF_ID = 7002;

    /** 启动/更新通知；失败返回 false 降级，不抛异常。 */
    public static boolean start(Context context, String text) {
        try {
            Intent intent = new Intent(context, BrowserProxyService.class)
                    .setAction("start").putExtra("text", text);
            context.startForegroundService(intent);
            return true;
        } catch (Throwable e) {
            Log.e(TAG, "[proxy-notif] start 失败（降级无通知）: "
                    + e.getMessage(), e);
            return false;
        }
    }

    public static void stop(Context context) {
        try {
            context.stopService(
                    new Intent(context, BrowserProxyService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String text = intent != null
                ? intent.getStringExtra("text") : null;
        if (text == null || text.isEmpty()) {
            text = "仅浏览器代理已连接";
        }
        try {
            NotificationManager nm =
                    getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL, "浏览器代理",
                        NotificationManager.IMPORTANCE_LOW);
                channel.setShowBadge(false);
                nm.createNotificationChannel(channel);
            }
            Intent open = new Intent(this, MainActivity.class)
                    .putExtra(V0221Logic.EXTRA_OPEN_PROXY, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pending = PendingIntent.getActivity(
                    this, 7002, open,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            Notification notification = new NotificationCompat.Builder(
                    this, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                    .setContentTitle(V0221Logic.BROWSER_PROXY_NOTIF_TITLE)
                    .setContentText(text)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(pending)
                    .build();
            int type = Build.VERSION.SDK_INT >= 34
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0;
            ServiceCompat.startForeground(this, NOTIF_ID, notification, type);
        } catch (Throwable e) {
            Log.e(TAG, "[proxy-notif] startForeground 失败（降级）: "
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
