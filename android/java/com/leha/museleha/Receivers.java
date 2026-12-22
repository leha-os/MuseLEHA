/*
 * MuseLEHA - Copyright Le Ha
 * SPDX-License-Identifier: Apache-2.0
 */
package com.leha.museleha;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Alarm + boot receivers for scheduled jobs. */
public final class Receivers {
    private Receivers() {}

    public static class AlarmReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Team Muse coordination alarms share this receiver (no extra
            // manifest registration): wakeup / pacing step / watchdog.
            long teamId = intent.getLongExtra(TeamStore.EXTRA_TEAM_ID, -1);
            if (teamId > 0) {
                String kind = intent.getStringExtra(TeamStore.EXTRA_TEAM_KIND);
                String stepKey = intent.getStringExtra(TeamStore.EXTRA_TEAM_STEP_KEY);
                long scheduled = intent.getLongExtra(
                        Scheduler.EXTRA_SCHEDULED_TIME, 0);
                if (TeamStore.KIND_WAKEUP.equals(kind)) {
                    TeamStore.onWakeup(context, teamId, scheduled, false);
                } else if (TeamStore.KIND_STEP.equals(kind)) {
                    TeamStore.executePendingStep(context, teamId,
                            stepKey == null ? "" : stepKey);
                } else if (TeamStore.KIND_WATCHDOG.equals(kind)) {
                    TeamStore.watchdogCheck(context, teamId,
                            stepKey == null ? "" : stepKey);
                }
                return;
            }
            long jobId = intent.getLongExtra(Scheduler.EXTRA_JOB_ID, -1);
            long scheduled = intent.getLongExtra(Scheduler.EXTRA_SCHEDULED_TIME, 0);
            Jobs.Job job = Jobs.find(context, jobId);
            if (job == null || !job.enabled) return;
            String occ = job.occurrenceKey(scheduled);
            if (occ.equals(job.lastRunKey)) return; // already handled
            boolean started = Scheduler.startJobService(context, job, scheduled, false, false);
            if (!started) {
                Store.Account account = Store.loadAccount(context, job.slot);
                AutoLog.add(context, job.slot, "job",
                        "Không khởi động được dịch vụ nền cho việc: "
                                + Scheduler.snippet(job.prompt));
                Notify.show(context, Notify.CH_JOB, 4000 + job.slot, job.slot,
                        "Việc theo lịch chưa chạy được · " + account.displayName(),
                        "Hệ thống chặn chạy nền. Chạm để mở tài khoản, kiểm tra quyền "
                                + "báo thức chính xác và tắt tối ưu pin cho MuseLEHA.");
                Scheduler.advanceAfterRun(context, job, occ);
            }
        }
    }

    public static class AutoBackupReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!AutoBackup.enabled(context)) return;
            final PendingResult pending = goAsync();
            final Context app = context.getApplicationContext();
            new Thread(() -> {
                try {
                    AutoBackup.runNow(app);
                } finally {
                    pending.finish();
                }
            }).start();
        }
    }

    public static class BootReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                    || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
                Scheduler.scheduleAll(context);
                Scheduler.checkMissed(context);
                // Restart keep-alive accounts.
                for (Store.Account a : Store.loadAccounts(context)) {
                    if (a.keepAlive && a.used()) {
                        Scheduler.startKeepAlive(context, a.slot);
                    }
                }
            }
        }
    }
}
