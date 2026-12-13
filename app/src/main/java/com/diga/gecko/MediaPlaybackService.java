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
 * 视频后台/息屏播放前台服务（同 z v0.3.5 思路）：MediaSession 播放时启动，
 * 通知栏可暂停/继续/停止。Gecko 侧 session 已设 suspendMediaWhenInactive=false，
 * 服务保活进程；vivo 后台策略下息屏是否持续播放需真机确认。
 *
 * v0.2.6 视频点播放闪退修复：旧版 start() 无 try/catch 直接
 * startForegroundService，服务内 plain startForeground(id, notification)
 * 不带类型。targetSdk 36 / Android 14+ 前台服务类型与启动时机要求更严
 * （BoxVpnService 早已用 ServiceCompat 带类型调用并降级），任一异常从
 * Gecko MediaSession delegate 冒泡就是整 App 闪退。现在媒体链全程
 * catch 降级：服务起不来只失去后台播放通知，视频前台继续播，
 * 错误经 Handler.onError 记 [media] 日志定位，绝不闪退。
 */
public class MediaPlaybackService extends Service {

    public interface Handler {
        void onPlay();

        void onPause();

        void onStop();

        /** 媒体服务降级/失败定位（记日志用），默认忽略。 */
        default void onError(String message) {
        }
    }

    private static Handler handler;
    private static final String TAG = "MediaPlayback";
    private static final String CHANNEL = "media-playback";
    private static final int NOTIF_ID = 7001;
    private String title = "zz";
    private boolean playing = true;

    public static void setHandler(Handler h) {
        handler = h;
    }

    private static void reportError(String where, Throwable e) {
        String message = "[media] " + where + " 失败（降级不闪退）: "
                + e.getClass().getSimpleName() + ": " + e.getMessage();
        Log.e(TAG, message, e);
        Handler h = handler;
        if (h != null) {
            try {
                h.onError(message);
            } catch (Throwable ignored) {
            }
        }
    }

    /** 启动后台播放服务；失败返回 false 降级，绝不抛异常闪退。 */
    public static boolean start(Context context, String title) {
        try {
            Intent intent = new Intent(context, MediaPlaybackService.class)
                    .setAction("start").putExtra("title", title)
                    .putExtra("playing", true);
            context.startForegroundService(intent);
            return true;
        } catch (Throwable e) {
            reportError("startForegroundService", e);
            return false;
        }
    }

    public static void update(Context context, String title, boolean playing) {
        try {
            Intent intent = new Intent(context, MediaPlaybackService.class)
                    .setAction("update").putExtra("title", title)
                    .putExtra("playing", playing);
            context.startForegroundService(intent);
        } catch (Throwable e) {
            reportError("update startForegroundService", e);
        }
    }

    public static void stop(Context context) {
        try {
            context.stopService(new Intent(context, MediaPlaybackService.class));
        } catch (Throwable e) {
            reportError("stopService", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            String action = intent != null ? intent.getAction() : null;
            if ("play".equals(action)) {
                playing = true;
                if (handler != null) handler.onPlay();
            } else if ("pause".equals(action)) {
                playing = false;
                if (handler != null) handler.onPause();
            } else if ("stop".equals(action)) {
                if (handler != null) handler.onStop();
                stopForeground(true);
                stopSelf();
                return START_NOT_STICKY;
            } else if (intent != null) {
                String t = intent.getStringExtra("title");
                if (t != null && !t.isEmpty()) title = t;
                playing = intent.getBooleanExtra("playing", true);
            }
        } catch (Throwable e) {
            reportError("onStartCommand handler", e);
        }
        if (!startForegroundCompat()) {
            // 前台服务起不来：降级停掉服务，视频前台继续播，不闪退
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    /**
     * 带类型 startForeground（Android 14+ 要求，同 BoxVpnService）；
     * 类型不被系统接受时降级 plain 调用，再失败返回 false 停服务。
     */
    private boolean startForegroundCompat() {
        Notification notification;
        try {
            notification = buildNotification();
        } catch (Throwable e) {
            reportError("buildNotification", e);
            return false;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                        this,
                        NOTIF_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, notification);
            }
            return true;
        } catch (Throwable e) {
            reportError("startForeground with type", e);
        }
        try {
            startForeground(NOTIF_ID, notification);
            return true;
        } catch (Throwable e) {
            reportError("startForeground fallback", e);
            return false;
        }
    }

    private Notification buildNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null && Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel(
                    CHANNEL, "媒体播放", NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openIntent = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(this, CHANNEL)
                        .setSmallIcon(android.R.drawable.ic_media_play)
                        .setContentTitle(title)
                        .setContentText(playing ? "播放中" : "已暂停")
                        .setContentIntent(openIntent)
                        .setOngoing(true)
                        .setOnlyAlertOnce(true);
        builder.addAction(playing
                        ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play,
                playing ? "暂停" : "继续", actionIntent(playing ? "pause" : "play", 1));
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel,
                "停止", actionIntent("stop", 2));
        return builder.build();
    }

    private PendingIntent actionIntent(String action, int requestCode) {
        Intent intent = new Intent(this, MediaPlaybackService.class)
                .setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | PendingIntent.FLAG_IMMUTABLE;
        // 通知栏动作在后台触发：用 getForegroundService 避免后台
        // startService 被系统拒绝/抛异常（服务 onStartCommand 必调
        // startForeground，满足 5 秒要求）
        if (Build.VERSION.SDK_INT >= 26) {
            return PendingIntent.getForegroundService(
                    this, requestCode, intent, flags);
        }
        return PendingIntent.getService(this, requestCode, intent, flags);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
