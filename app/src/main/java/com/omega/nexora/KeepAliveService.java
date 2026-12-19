package com.omega.nexora;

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

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.concurrent.atomic.AtomicBoolean;

/** Keeps the app alive on aggressive phones and syncs every 20 seconds. */
public class KeepAliveService extends Service {
    private static final String CHANNEL = "nexora_sms";
    private static final int NOTIF_ID = 1001;
    private volatile boolean running = false;
    private Thread workerThread;
    private final AtomicBoolean observerSyncInFlight = new AtomicBoolean(false);
    private android.database.ContentObserver observer;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Projects.hasAny(this)) { stopSelf(); return START_NOT_STICKY; }
        createChannel();
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
        if (observer == null) {
            observer = new android.database.ContentObserver(new android.os.Handler(android.os.Looper.getMainLooper())) {
                @Override public void onChange(boolean selfChange) {
                    if (!running || !observerSyncInFlight.compareAndSet(false, true)) return;
                    final Context app = getApplicationContext();
                    Thread t = new Thread(() -> {
                        try {
                            if (running) Sync.flush(app);
                        } catch (Exception ignored) {
                        } finally {
                            observerSyncInFlight.set(false);
                        }
                    }, "nexora-observer-sync");
                    t.setDaemon(true);
                    t.start();
                }
            };
            try { getContentResolver().registerContentObserver(android.net.Uri.parse("content://sms"), true, observer); }
            catch (Exception ignored) { }
        }
        if (!running) {
            running = true;
            final Context app = getApplicationContext();
            workerThread = new Thread(() -> {
                while (running && !Thread.currentThread().isInterrupted()) {
                    try {
                        Sync.flush(app);
                        Thread.sleep(20000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (Exception ignored) { }
                }
            }, "nexora-keepalive-sync");
            workerThread.setDaemon(true);
            workerThread.start();
        }
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (Projects.hasAny(this)) {
            createChannel();
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.notify(NOTIF_ID, buildNotification());
            }
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        if (workerThread != null) {
            workerThread.interrupt();
            workerThread = null;
        }
        if (observer != null) {
            try { getContentResolver().unregisterContentObserver(observer); } catch (Exception ignored) { }
            observer = null;
        }
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) { }
        super.onDestroy();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            Context loc = LocaleManager.wrap(this);
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL,
                    loc.getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Context loc = LocaleManager.wrap(this);
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_sms)
                .setColor(ContextCompat.getColor(loc, R.color.nx_primary_cyan))
                .setContentTitle(loc.getString(R.string.notif_service_title))
                .setContentText(loc.getString(R.string.notif_service_text))
                .setOngoing(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    public static void start(Context c) {
        if (c == null) return;
        try { ContextCompat.startForegroundService(c, new Intent(c, KeepAliveService.class)); }
        catch (Exception ignored) { }
    }

    public static void stop(Context c) {
        if (c == null) return;
        try { c.stopService(new Intent(c, KeepAliveService.class)); }
        catch (Exception ignored) { }
    }
}
