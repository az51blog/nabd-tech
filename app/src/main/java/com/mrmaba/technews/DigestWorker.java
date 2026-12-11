package com.mrmaba.technews;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.ArrayList;
import java.util.List;

/** Once a day: one notification with the five newest stories. */
public class DigestWorker extends Worker {

    private static final int DIGEST_SIZE = 5;

    public DigestWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        Prefs prefs = new Prefs(context);
        if (!prefs.digestEnabled()) {
            return Result.success();
        }
        List<NewsItem> items = new FeedRepository(context).refreshBlocking();
        if (items.isEmpty()) {
            return Result.retry();
        }
        List<NewsItem> top = new ArrayList<>();
        for (NewsItem item : items) {
            if (top.size() >= DIGEST_SIZE) {
                break;
            }
            top.add(item);
        }
        NotificationHelper.notifyDigest(context, top);
        return Result.success();
    }
}
