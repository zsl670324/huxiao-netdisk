package cc.huxiao.netdisk;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/** 前台服务：上传/下载期间常驻通知，防止切后台/息屏被系统杀进程断开。 */
public class TransferService extends Service {
    static final String CH = "transfer";
    static final int NID = 1001;
    static volatile Runnable cancelAction;
    static volatile boolean running = false;

    static void start(Context c, String title, Runnable cancel) {
        cancelAction = cancel;
        Intent i = new Intent(c, TransferService.class);
        i.setAction("START");
        i.putExtra("title", title);
        i.putExtra("text", "准备中…");
        i.putExtra("percent", 0);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignored) {}
    }

    static void update(Context c, String title, String text, int percent) {
        if (!running) return;
        Intent i = new Intent(c, TransferService.class);
        i.setAction("UPDATE");
        i.putExtra("title", title);
        i.putExtra("text", text);
        i.putExtra("percent", percent);
        try { c.startService(i); } catch (Exception ignored) {}
    }

    static void finish(Context c, String title, String text) {
        Intent i = new Intent(c, TransferService.class);
        i.setAction("FINISH");
        i.putExtra("title", title);
        i.putExtra("text", text);
        try { c.startService(i); } catch (Exception ignored) {}
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        ensureChannel();
        String action = intent == null ? null : intent.getAction();
        if (action == null) {
            // 进程被杀后系统重启服务：任务已中断，明确提示失败，不假装成功
            notifyDone("传输已中断", "应用进程被系统结束，请重新上传（支持断点续传）");
            stopSelf();
            return START_NOT_STICKY;
        }
        String title = intent.getStringExtra("title");
        String text = intent.getStringExtra("text");
        int percent = intent.getIntExtra("percent", 0);
        switch (action) {
            case "CANCEL": {
                Runnable r = cancelAction;
                if (r != null) r.run();
                break;
            }
            case "FINISH": {
                running = false;
                cancelAction = null;
                notifyDone(title, text);
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                break;
            }
            default: { // START / UPDATE
                running = true;
                Notification n = buildProgress(title, text, percent);
                if (Build.VERSION.SDK_INT >= 29) {
                    // FOREGROUND_SERVICE_TYPE_DATA_SYNC = 1
                    startForeground(NID, n, 1);
                } else {
                    startForeground(NID, n);
                }
            }
        }
        return START_STICKY;
    }

    void ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CH) == null) {
                NotificationChannel ch = new NotificationChannel(
                    CH, "文件传输", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("上传/下载进度");
                nm.createNotificationChannel(ch);
            }
        }
    }

    PendingIntent openApp() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 0, i,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    Notification buildProgress(String title, String text, int percent) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        Intent cancel = new Intent(this, TransferService.class);
        cancel.setAction("CANCEL");
        PendingIntent cancelPi = PendingIntent.getService(this, 1, cancel,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        b.setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title == null ? "虎啸网盘传输中" : title)
            .setContentText(text == null ? "" : text)
            .setProgress(100, Math.max(0, Math.min(100, percent)), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(new Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel, "取消", cancelPi).build());
        return b.build();
    }

    void notifyDone(String title, String text) {
        ensureChannel();
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title == null ? "虎啸网盘" : title)
            .setContentText(text == null ? "" : text)
            .setAutoCancel(true)
            .setContentIntent(openApp());
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.notify(NID + 1, b.build());
    }
}
