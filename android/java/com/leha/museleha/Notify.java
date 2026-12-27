package com.leha.museleha;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;

/** Notifications for auto-download, auto-approve/payment, jobs, keep-alive. */
public final class Notify {
    // 1.9.6: NEW channel id on purpose. Android locks a channel's
    // importance at first creation, so the old "downloads" channel
    // (IMPORTANCE_DEFAULT = sound + heads-up peek) can never be made
    // silent in place. Downloads must only sit in the status-bar
    // shade: IMPORTANCE_LOW, no sound, no peek, no badge.
    public static final String CH_DOWNLOAD = "downloads_silent";
    public static final String CH_APPROVE = "approvals";
    public static final String CH_JOB = "jobs";
    public static final String CH_KEEPALIVE = "keepalive";
    public static final String CH_TEAM = "team";

    /** Extras carried by a download-error notification tap: the account
     *  activity (correct per-account process/cookies) retries the file. */
    public static final String EXTRA_RETRY_URL = "retryDownloadUrl";
    public static final String EXTRA_RETRY_NAME = "retryDownloadName";

    private Notify() {}

    private static volatile boolean channelsReady = false;

    public static void ensureChannels(Context ctx) {
        if (channelsReady) return;
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel dl = new NotificationChannel(CH_DOWNLOAD,
                "Tải tệp", NotificationManager.IMPORTANCE_LOW);
        dl.setDescription("Tiến trình tải tệp — chỉ hiện khi vuốt thanh trạng thái xuống");
        dl.setShowBadge(false);
        dl.enableVibration(false);
        dl.setSound(null, null);
        nm.createNotificationChannel(dl);
        nm.createNotificationChannel(new NotificationChannel(CH_APPROVE,
                "Tự duyệt / thanh toán", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(CH_JOB,
                "Lịch gửi việc", NotificationManager.IMPORTANCE_HIGH));
        nm.createNotificationChannel(new NotificationChannel(CH_TEAM,
                "Đội Muse phối hợp", NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel keep = new NotificationChannel(CH_KEEPALIVE,
                "Tài khoản chạy nền", NotificationManager.IMPORTANCE_LOW);
        keep.setShowBadge(false);
        nm.createNotificationChannel(keep);
        channelsReady = true;
    }


    /** Download notification body in Inter via a custom
     *  content view; system shade chrome stays (decorated style). */
    private static RemoteViews downloadView(Context ctx, String title,
            String text, int progress, boolean indeterminate) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(),
                R.layout.notification_download);
        rv.setTextViewText(R.id.notif_title, title);
        rv.setTextViewText(R.id.notif_text, text);
        if (progress >= 0) {
            rv.setViewVisibility(R.id.notif_progress,
                    android.view.View.VISIBLE);
            rv.setProgressBar(R.id.notif_progress, 100, progress,
                    indeterminate);
        } else {
            rv.setViewVisibility(R.id.notif_progress,
                    android.view.View.GONE);
        }
        return rv;
    }

    private static Notification.Builder downloadBuilder(Context ctx,
            String title, String text, int progress,
            boolean indeterminate) {
        RemoteViews rv = downloadView(ctx, title, text, progress,
                indeterminate);
        return new Notification.Builder(ctx, CH_DOWNLOAD)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.DecoratedCustomViewStyle())
                .setCustomContentView(rv)
                .setCustomBigContentView(rv);
    }

    public static PendingIntent openAccountIntent(Context ctx, int slot) {
        Intent i = new Intent(ctx, Store.activityClass(slot));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(ctx, 1000 + slot, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void show(Context ctx, String channel, int id, int slot,
                            String title, String text) {
        ensureChannels(ctx);
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification n = new Notification.Builder(ctx, channel)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(openAccountIntent(ctx, slot))
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(id, n);
        } catch (Exception ignored) {
        }
    }

    /** Ongoing download progress (indeterminate when total unknown). */
    public static void showProgress(Context ctx, int id, int slot,
            String title, String text, long done, long total) {
        ensureChannels(ctx);
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        String label = text;
        if (total > 0 && done > 0) {
            label = text + " · " + Math.min(100, done * 100 / total) + "% · "
                    + mb(done) + "/" + mb(total) + " MB";
        } else if (done > 0) {
            label = text + " · " + mb(done) + " MB";
        }
        Notification.Builder b = downloadBuilder(ctx, title, label,
                total > 0 ? (int) Math.min(100, done * 100 / total) : 0,
                total <= 0)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentIntent(openAccountIntent(ctx, slot))
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setOnlyAlertOnce(true);
        if (total > 0) {
            b.setProgress(100, (int) Math.min(100, done * 100 / total), false);
        } else {
            b.setProgress(0, 0, true);
        }
        try { nm.notify(id, b.build()); } catch (Exception ignored) {}
    }

    private static String mb(long bytes) {
        double v = bytes / 1048576.0;
        return v >= 100 ? String.valueOf(Math.round(v))
                : String.format(java.util.Locale.US, "%.1f", v);
    }

    /** Download done; tapping the notification opens the file. */
    public static void showDownloadDone(Context ctx, int id, int slot,
            String title, String text, android.net.Uri uri, String mime) {
        ensureChannels(ctx);
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        PendingIntent open = openAccountIntent(ctx, slot);
        if (uri != null) {
            Intent view = new Intent(Intent.ACTION_VIEW);
            view.setDataAndType(uri, mime != null ? mime : "*/*");
            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                open = PendingIntent.getActivity(ctx, 5000 + id, view,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE);
            } catch (Exception ignored) {}
        }
        Notification n = downloadBuilder(ctx, title, text, -1, false)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build();
        try { nm.notify(id, n); } catch (Exception ignored) {}
    }

    /** Download failed; replaces the ongoing progress notification (same
     *  id) so no stuck spinner remains. Tapping retries in the account. */
    public static void showDownloadError(Context ctx, int id, int slot,
            String title, String text, String retryUrl, String retryName) {
        ensureChannels(ctx);
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        PendingIntent open = openAccountIntent(ctx, slot);
        if (retryUrl != null) {
            Intent i = new Intent(ctx, Store.activityClass(slot));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            i.putExtra(EXTRA_RETRY_URL, retryUrl);
            i.putExtra(EXTRA_RETRY_NAME, retryName);
            try {
                open = PendingIntent.getActivity(ctx, 7000 + id, i,
                        PendingIntent.FLAG_UPDATE_CURRENT
                                | PendingIntent.FLAG_IMMUTABLE);
            } catch (Exception ignored) {}
        }
        Notification n = downloadBuilder(ctx, title,
                text + (retryUrl != null ? " — chạm để thử lại." : ""),
                -1, false)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .build();
        try { nm.notify(id, n); } catch (Exception ignored) {}
    }

    public static Notification keepAliveNotification(Context ctx, int slot, String name) {
        ensureChannels(ctx);
        return new Notification.Builder(ctx, CH_KEEPALIVE)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("MuseLEHA đang chạy nền: " + name)
                .setContentText("Tài khoản " + slot + " giữ kết nối để tự tải tệp, "
                        + "tự duyệt và gửi việc theo lịch. Chạm để mở.")
                .setContentIntent(openAccountIntent(ctx, slot))
                .setOngoing(true)
                .build();
    }

    /** Team notification; tapping opens TeamActivity at that workflow. */
    public static void showTeam(Context ctx, long workflowId, String title, String text) {
        ensureChannels(ctx);
        NotificationManager nm = (NotificationManager)
                ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent i = new Intent(ctx, TeamActivity.class);
        i.putExtra(TeamStore.EXTRA_TEAM_ID, workflowId);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx,
                6000 + (int) (workflowId & 0xffff), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(ctx, CH_TEAM)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(6000 + (int) (workflowId & 0xffff), n);
        } catch (Exception ignored) {
        }
    }

    public static Notification teamRunningNotification(Context ctx, int slot,
                                                       String accountName,
                                                       String stepLabel) {
        ensureChannels(ctx);
        return new Notification.Builder(ctx, CH_TEAM)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Đội Muse đang chạy: " + stepLabel)
                .setContentText("Tài khoản " + accountName
                        + " đang thực hiện bước phối hợp và chờ Muse trả lời…")
                .setContentIntent(openAccountIntent(ctx, slot))
                .setOngoing(true)
                .build();
    }

    public static Notification jobRunningNotification(Context ctx, int slot, String name) {
        ensureChannels(ctx);
        return new Notification.Builder(ctx, CH_JOB)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("MuseLEHA đang gửi việc: " + name)
                .setContentText("Đang mở Muse và gửi nội dung theo lịch…")
                .setContentIntent(openAccountIntent(ctx, slot))
                .setOngoing(true)
                .build();
    }
}
