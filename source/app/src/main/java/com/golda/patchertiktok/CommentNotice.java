package com.golda.patchertiktok;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import com.golda.patchertiktok.I18n.S;

/** One silent notification from TikTok. Keep post and author details off the lock screen. */
final class CommentNotice {
    private static final String CHANNEL = "tiktokpatchxposed_comments";
    private static final int ID = 0x7470_0002;
    private final Context app;
    private final long started = System.currentTimeMillis();
    private NotificationManager manager;
    private PendingIntent open;
    private long next = 2000;

    CommentNotice(Context app) { this.app = app; }

    void update(long elapsed, String state, String amount, int percent) {
        if (elapsed < next) return;
        next = elapsed + (post(state, amount, percent, false) ? 3000 : 30000);
    }

    boolean finish(String message, boolean visible) {
        if (!visible && post(I18n.get(S.DL_COMMENTS), message, -1, true)) return true;
        if (manager != null) {
            try { manager.cancel(CHANNEL, ID); } catch (RuntimeException ignored) { }
        }
        return false;
    }

    // This runs as TikTok. The permission check below uses the host application.
    @android.annotation.SuppressLint("NotificationPermission")
    private boolean post(String title, String text, int percent, boolean done) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) return false;
            if (manager == null) {
                NotificationManager service = app.getSystemService(NotificationManager.class);
                if (service == null || !service.areNotificationsEnabled()) return false;
                service.createNotificationChannel(new NotificationChannel(CHANNEL, I18n.get(S.DL_COMMENTS),
                        NotificationManager.IMPORTANCE_LOW));
                Intent launch = app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
                if (launch != null) open = PendingIntent.getActivity(app, ID, launch, PendingIntent.FLAG_IMMUTABLE);
                manager = service;
            }
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
            Notification.Builder builder = new Notification.Builder(app, CHANNEL)
                    .setSmallIcon(done ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_sys_download)
                    .setContentTitle(title).setContentText(text).setContentIntent(open)
                    .setVisibility(Notification.VISIBILITY_PRIVATE).setOnlyAlertOnce(true)
                    .setOngoing(!done).setAutoCancel(done).setTimeoutAfter(done ? 180000 : 45000);
            if (!done) builder.setWhen(started).setUsesChronometer(true).setCategory(Notification.CATEGORY_PROGRESS)
                    .setProgress(100, Math.max(0, percent), percent < 0);
            manager.notify(CHANNEL, ID, builder.build());
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
