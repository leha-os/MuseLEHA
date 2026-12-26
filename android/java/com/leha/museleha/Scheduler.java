package com.leha.museleha;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * AlarmManager scheduling for per-account jobs. Exact alarms when the user
 * has granted SCHEDULE_EXACT_ALARM, otherwise inexact allow-while-idle.
 * Missed runs are never silent: within 2h grace they run late ("chạy bù"),
 * after that they are marked missed and notified.
 */
public final class Scheduler {
    public static final String EXTRA_JOB_ID = "jobId";
    public static final String EXTRA_SCHEDULED_TIME = "scheduledTime";
    public static final String EXTRA_LATE = "late";
    public static final String EXTRA_MANUAL = "manual";
    private static final long GRACE_MS = 2L * 60 * 60 * 1000;

    private Scheduler() {}

    public static boolean canExact(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    private static PendingIntent alarmIntent(Context ctx, Jobs.Job job, long when) {
        Intent i = new Intent(ctx, Receivers.AlarmReceiver.class);
        i.putExtra(EXTRA_JOB_ID, job.id);
        i.putExtra(EXTRA_SCHEDULED_TIME, when);
        i.putExtra(Store.EXTRA_SLOT, job.slot);
        return PendingIntent.getBroadcast(ctx, (int) (job.id & 0x3fffffff), i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** (Re)schedule one job from its stored nextRun. */
    public static void schedule(Context ctx, Jobs.Job job) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        if (!job.enabled || job.nextRun <= 0
                || Store.isOff(ctx, job.slot)) {
            // Off: job paused (kept, not deleted/disabled).
            am.cancel(alarmIntent(ctx, job, job.nextRun));
            return;
        }
        PendingIntent pi = alarmIntent(ctx, job, job.nextRun);
        try {
            if (canExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, job.nextRun, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, job.nextRun, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, job.nextRun, pi);
        }
    }

    public static void cancel(Context ctx, Jobs.Job job) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(alarmIntent(ctx, job, job.nextRun));
    }

    private static final int AUTO_BACKUP_REQUEST = 0x3f000001;

    private static PendingIntent autoBackupIntent(Context ctx) {
        Intent i = new Intent(ctx, Receivers.AutoBackupReceiver.class);
        return PendingIntent.getBroadcast(ctx, AUTO_BACKUP_REQUEST, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** (Re)schedule the next automatic backup, or cancel when disabled. */
    public static void scheduleAutoBackup(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = autoBackupIntent(ctx);
        if (!AutoBackup.enabled(ctx)) {
            am.cancel(pi);
            return;
        }
        long when = AutoBackup.nextRun(ctx, System.currentTimeMillis());
        try {
            if (canExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
    }

    public static void scheduleAll(Context ctx) {
        scheduleAutoBackup(ctx);
        for (Jobs.Job job : Jobs.loadAll(ctx)) {
            if (job.enabled && job.nextRun > System.currentTimeMillis()) {
                schedule(ctx, job);
            }
        }
        TeamStore.rescheduleAll(ctx);
    }

    // ---------- Team Muse coordination alarms ----------
    // All team alarms go through Receivers.AlarmReceiver (already in the
    // manifest) distinguished by TeamStore.EXTRA_TEAM_KIND, so no new
    // receiver registration is needed. Request-code ranges are disjoint
    // from job alarms (job.id & 0x3fffffff) and auto-backup (0x3f000001).

    private static PendingIntent teamIntent(Context ctx, TeamStore.Workflow wf,
                                            String kind, String stepKey, long when) {
        Intent i = new Intent(ctx, Receivers.AlarmReceiver.class);
        i.putExtra(TeamStore.EXTRA_TEAM_ID, wf.id);
        i.putExtra(TeamStore.EXTRA_TEAM_KIND, kind);
        i.putExtra(TeamStore.EXTRA_TEAM_STEP_KEY, stepKey == null ? "" : stepKey);
        i.putExtra(EXTRA_SCHEDULED_TIME, when);
        int base = TeamStore.KIND_WAKEUP.equals(kind) ? 0x41000000
                : TeamStore.KIND_STEP.equals(kind) ? 0x42000000 : 0x43000000;
        int request = base | (int) (wf.id & 0xffffff);
        return PendingIntent.getBroadcast(ctx, request, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void setAlarm(Context ctx, long when, PendingIntent pi) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        try {
            if (canExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            }
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
    }

    private static void cancelAlarm(Context ctx, PendingIntent pi) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pi);
    }

    /** (Re)schedule one workflow's wakeup from its stored nextWakeup. */
    public static void scheduleTeamWakeup(Context ctx, TeamStore.Workflow wf) {
        if (!wf.wakeupEnabled || wf.nextWakeup <= 0) {
            cancelAlarm(ctx, teamIntent(ctx, wf, TeamStore.KIND_WAKEUP, "", 0));
            return;
        }
        setAlarm(ctx, wf.nextWakeup,
                teamIntent(ctx, wf, TeamStore.KIND_WAKEUP, "", wf.nextWakeup));
    }

    /** Arm the pacing/retry alarm for the workflow's pending step. */
    public static void scheduleTeamStepAlarm(Context ctx, TeamStore.Workflow wf,
                                             long when) {
        setAlarm(ctx, when, teamIntent(ctx, wf, TeamStore.KIND_STEP,
                wf.pendingStepKey, when));
    }

    public static void cancelTeamStepAlarm(Context ctx, TeamStore.Workflow wf) {
        cancelAlarm(ctx, teamIntent(ctx, wf, TeamStore.KIND_STEP,
                wf.pendingStepKey, 0));
    }

    /** Arm the no-result watchdog for the executing step. */
    public static void scheduleTeamWatchdog(Context ctx, TeamStore.Workflow wf,
                                            long when) {
        setAlarm(ctx, when, teamIntent(ctx, wf, TeamStore.KIND_WATCHDOG,
                wf.executingStepKey, when));
    }

    public static void cancelTeamAlarms(Context ctx, TeamStore.Workflow wf) {
        cancelAlarm(ctx, teamIntent(ctx, wf, TeamStore.KIND_WAKEUP, "", 0));
        cancelAlarm(ctx, teamIntent(ctx, wf, TeamStore.KIND_STEP, "", 0));
        cancelAlarm(ctx, teamIntent(ctx, wf, TeamStore.KIND_WATCHDOG, "", 0));
    }

    /** Start the account-process foreground service to run a team step. */
    public static boolean startTeamStepService(Context ctx, int slot,
                                               long workflowId, String stepKey) {
        try {
            Class<?> svc = Class.forName("com.leha.museleha.Acc"
                    + String.format("%02d", slot) + "Service");
            Intent i = new Intent(ctx, svc);
            i.setAction(AccountService.ACTION_RUN_TEAM_STEP);
            i.putExtra(TeamStore.EXTRA_TEAM_ID, workflowId);
            i.putExtra(TeamStore.EXTRA_TEAM_STEP_KEY, stepKey);
            ctx.startForegroundService(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Start the account-process foreground service to run a job now. */
    public static boolean startJobService(Context ctx, Jobs.Job job, long scheduledTime,
                                          boolean late, boolean manual) {
        try {
            Class<?> svc = Class.forName("com.leha.museleha.Acc"
                    + String.format("%02d", job.slot) + "Service");
            Intent i = new Intent(ctx, svc);
            i.setAction(AccountService.ACTION_RUN_JOB);
            i.putExtra(EXTRA_JOB_ID, job.id);
            i.putExtra(EXTRA_SCHEDULED_TIME, scheduledTime);
            i.putExtra(EXTRA_LATE, late);
            i.putExtra(EXTRA_MANUAL, manual);
            ctx.startForegroundService(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean startKeepAlive(Context ctx, int slot) {
        if (Store.isOff(ctx, slot)) return false; // Off: no keep-alive
        try {
            Class<?> svc = Class.forName("com.leha.museleha.Acc"
                    + String.format("%02d", slot) + "Service");
            Intent i = new Intent(ctx, svc);
            i.setAction(AccountService.ACTION_KEEP_ALIVE);
            ctx.startForegroundService(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static void stopKeepAlive(Context ctx, int slot) {
        try {
            Class<?> svc = Class.forName("com.leha.museleha.Acc"
                    + String.format("%02d", slot) + "Service");
            Intent i = new Intent(ctx, svc);
            i.setAction(AccountService.ACTION_STOP_KEEP_ALIVE);
            ctx.startService(i);
        } catch (Exception ignored) {
        }
    }

    /**
     * Handle enabled jobs whose nextRun is in the past and not yet handled.
     * Called on boot and when the main screen opens.
     */
    public static void checkMissed(Context ctx) {
        TeamStore.checkMissed(ctx);
        long now = System.currentTimeMillis();
        List<Jobs.Job> jobs = Jobs.loadAll(ctx);
        for (Jobs.Job job : jobs) {
            if (!job.enabled || job.nextRun <= 0) continue;
            if (Store.isOff(ctx, job.slot)) continue; // paused while Off
            if (job.nextRun > now - 90_000) continue; // future or alarm firing now
            String occ = job.occurrenceKey(job.nextRun);
            if (occ.equals(job.lastRunKey)) continue;
            Store.Account account = Store.loadAccount(ctx, job.slot);
            String when = new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                    .format(new Date(job.nextRun));
            if (now - job.nextRun <= GRACE_MS) {
                AutoLog.add(ctx, job.slot, "job",
                        "Chạy bù việc lỡ lúc " + when + ": " + snippet(job.prompt));
                boolean started = startJobService(ctx, job, job.nextRun, true, false);
                if (!started) {
                    Notify.show(ctx, Notify.CH_JOB, 4000 + job.slot, job.slot,
                            "Việc theo lịch chưa chạy được · " + account.displayName(),
                            "Chạm để mở tài khoản rồi gửi lại: " + snippet(job.prompt));
                    // Mark handled to avoid repeated attempts; advance schedule.
                    advanceAfterRun(ctx, job, occ);
                }
            } else {
                AutoLog.add(ctx, job.slot, "job",
                        "Bỏ lỡ việc lúc " + when + " (quá 2 giờ): " + snippet(job.prompt));
                Notify.show(ctx, Notify.CH_JOB, 4000 + job.slot, job.slot,
                        "Đã bỏ lỡ việc theo lịch · " + account.displayName(),
                        "Việc lúc " + when + " không chạy vì máy tắt/app bị dừng quá lâu: "
                                + snippet(job.prompt));
                advanceAfterRun(ctx, job, occ);
            }
        }
    }

    /** Mark occurrence handled, compute+schedule the next one (or disable once-jobs). */
    public static void advanceAfterRun(Context ctx, Jobs.Job job, String occurrenceKey) {
        job.lastRunKey = occurrenceKey;
        if (job.repeat == Jobs.REPEAT_ONCE) {
            job.enabled = false;
            job.nextRun = 0;
        } else {
            job.nextRun = Jobs.computeNextRun(job, System.currentTimeMillis());
        }
        Jobs.upsert(ctx, job);
        schedule(ctx, job);
    }

    public static String snippet(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > 120 ? t.substring(0, 120) + "…" : t;
    }
}
