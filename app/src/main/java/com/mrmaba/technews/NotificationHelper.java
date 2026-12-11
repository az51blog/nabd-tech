package com.mrmaba.technews;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import java.util.List;

/** Two notification channels: one for a new story, one for the morning digest. */
public final class NotificationHelper {

    public static final String CHANNEL_NEW = "new_stories";
    public static final String CHANNEL_DIGEST = "digest";
    private static final int ID_NEW = 1001;
    private static final int ID_DIGEST = 2001;

    private NotificationHelper() {
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        NotificationChannel news = new NotificationChannel(
                CHANNEL_NEW, "أخبار جديدة", NotificationManager.IMPORTANCE_DEFAULT);
        news.setDescription("تنبيه عند وصول خبر تقني جديد");
        NotificationChannel digest = new NotificationChannel(
                CHANNEL_DIGEST, "ملخص الصباح", NotificationManager.IMPORTANCE_DEFAULT);
        digest.setDescription("أهم خمسة أخبار مرة واحدة في اليوم");
        manager.createNotificationChannel(news);
        manager.createNotificationChannel(digest);
    }

    public static void notifyNewStory(Context context, NewsItem item) {
        ensureChannels(context);
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(
                context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_NEW)
                .setSmallIcon(R.drawable.ic_stat_news)
                .setContentTitle(item.title)
                .setContentText(item.source)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(item.title))
                .setAutoCancel(true)
                .setContentIntent(pending);
        post(context, ID_NEW, builder);
    }

    public static void notifyDigest(Context context, List<NewsItem> top) {
        ensureChannels(context);
        if (top.isEmpty()) {
            return;
        }
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(
                context, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.InboxStyle style = new NotificationCompat.InboxStyle();
        for (NewsItem item : top) {
            style.addLine(item.title);
        }
        style.setBigContentTitle("أهم " + top.size() + " أخبار تقنية");
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_DIGEST)
                .setSmallIcon(R.drawable.ic_stat_news)
                .setContentTitle("ملخص الصباح")
                .setContentText(top.get(0).title)
                .setStyle(style)
                .setAutoCancel(true)
                .setContentIntent(pending);
        post(context, ID_DIGEST, builder);
    }

    private static void post(Context context, int id, NotificationCompat.Builder builder) {
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build());
        } catch (SecurityException ignored) {
            // notification permission not granted
        }
    }
}
