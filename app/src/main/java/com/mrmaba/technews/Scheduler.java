package com.mrmaba.technews;

import android.content.Context;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/** Schedules the background jobs that back the two notifications. */
public final class Scheduler {

    /** How often the app looks for a new story. */
    public static final int NEW_STORY_INTERVAL_HOURS = 2;
    private static final String WORK_NEW = "nabd-new-stories";
    private static final String WORK_DIGEST = "nabd-digest";

    private Scheduler() {
    }

    public static void apply(Context context) {
        Context app = context.getApplicationContext();
        Prefs prefs = new Prefs(app);
        WorkManager manager = WorkManager.getInstance(app);
        Constraints network = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build();

        if (prefs.notifyNew()) {
            PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                    RefreshWorker.class, NEW_STORY_INTERVAL_HOURS, TimeUnit.HOURS)
                    .setConstraints(network)
                    .build();
            manager.enqueueUniquePeriodicWork(WORK_NEW, ExistingPeriodicWorkPolicy.UPDATE, request);
        } else {
            manager.cancelUniqueWork(WORK_NEW);
        }

        if (prefs.digestEnabled()) {
            PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(
                    DigestWorker.class, 24, TimeUnit.HOURS)
                    .setInitialDelay(millisUntilNext(prefs.digestHour(), prefs.digestMinute()), TimeUnit.MILLISECONDS)
                    .setConstraints(network)
                    .build();
            manager.enqueueUniquePeriodicWork(WORK_DIGEST, ExistingPeriodicWorkPolicy.UPDATE, request);
        } else {
            manager.cancelUniqueWork(WORK_DIGEST);
        }
    }

    /** Delay until the next occurrence of the chosen local time. */
    static long millisUntilNext(int hour, int minute) {
        Calendar now = Calendar.getInstance();
        Calendar target = Calendar.getInstance();
        target.set(Calendar.HOUR_OF_DAY, hour);
        target.set(Calendar.MINUTE, minute);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);
        if (!target.after(now)) {
            target.add(Calendar.DAY_OF_YEAR, 1);
        }
        return target.getTimeInMillis() - now.getTimeInMillis();
    }
}
