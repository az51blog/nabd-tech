package com.mrmaba.technews;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.List;

/** Periodic check: fetch, and if the newest story changed, post one notification. */
public class RefreshWorker extends Worker {

    public RefreshWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        Prefs prefs = new Prefs(context);
        if (!prefs.notifyNew()) {
            return Result.success();
        }
        List<NewsItem> items = new FeedRepository(context).refreshBlocking();
        if (items.isEmpty()) {
            return Result.retry();
        }
        NewsItem newest = items.get(0);
        String lastSeen = prefs.lastSeenLink();
        if (lastSeen == null) {
            prefs.setLastSeenLink(newest.link);
            return Result.success();
        }
        if (newest.link != null && !newest.link.equals(lastSeen)) {
            prefs.setLastSeenLink(newest.link);
            NotificationHelper.notifyNewStory(context, newest);
        }
        return Result.success();
    }
}
