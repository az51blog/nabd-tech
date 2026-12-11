package com.mrmaba.technews;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/**
 * Fetches the enabled Arabic feeds in parallel, merges them newest first and keeps
 * the last result on disk so the app opens with content offline.
 */
public final class FeedRepository {

    public interface Callback {
        void onLoaded(List<NewsItem> items, boolean fromCache, int sourcesOk, String error);
    }

    private static final int MAX_ITEMS = 150;
    private static final int PER_FEED_TIMEOUT_MS = 15000;
    /**
     * A direct Arabic outlet is worth this much freshness against an aggregator item,
     * so his own sources are not pushed under a wall of Google News rows.
     */
    private static final long DIRECT_SOURCE_BONUS_MS = 4L * 60 * 60 * 1000;

    private int lastOkCount;

    private final File cacheFile;
    private final Prefs prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService orchestration = Executors.newSingleThreadExecutor();

    public FeedRepository(Context context) {
        Context app = context.getApplicationContext();
        this.cacheFile = new File(app.getFilesDir(), "news_cache4.json");
        this.prefs = new Prefs(app);
    }

    public void loadCached(final Callback callback) {
        orchestration.execute(() -> {
            final List<NewsItem> cached = readCache();
            main.post(() -> {
                if (!cached.isEmpty()) {
                    callback.onLoaded(cached, true, 0, null);
                }
            });
        });
    }

    public void refresh(final Callback callback) {
        orchestration.execute(() -> {
            final List<NewsItem> items = refreshBlocking();
            final int ok = lastOkCount;
            main.post(() -> callback.onLoaded(items, false, ok,
                    items.isEmpty() ? "no feed could be reached" : null));
        });
    }

    /** Synchronous fetch, used by the UI thread wrapper and by the background workers. */
    public List<NewsItem> refreshBlocking() {
        List<FeedSource> enabled = new ArrayList<>();
        for (FeedSource source : FeedSource.ALL) {
            if (prefs.isSourceEnabled(source.url)) {
                enabled.add(source);
            }
        }
        if (enabled.isEmpty()) {
            return Collections.emptyList();
        }

        ExecutorService workers = Executors.newFixedThreadPool(Math.min(5, enabled.size()));
        List<Callable<List<NewsItem>>> tasks = new ArrayList<>();
        for (final FeedSource source : enabled) {
            tasks.add(() -> fetchFeed(source));
        }
        List<NewsItem> merged = new ArrayList<>();
        int ok = 0;
        try {
            List<Future<List<NewsItem>>> results = workers.invokeAll(tasks, 45, TimeUnit.SECONDS);
            for (Future<List<NewsItem>> future : results) {
                try {
                    List<NewsItem> items = future.get();
                    if (items != null && !items.isEmpty()) {
                        merged.addAll(items);
                        ok++;
                    }
                } catch (Exception ignored) {
                    // skip this feed
                }
            }
        } catch (Exception ignored) {
            // fall through with whatever arrived
        }
        workers.shutdownNow();
        lastOkCount = ok;

        merged = dedupeAndSort(merged);
        if (!merged.isEmpty()) {
            writeCache(merged);
        }
        return merged;
    }

    private int countReachable() {
        return lastOkCount;
    }

    private List<NewsItem> dedupeAndSort(List<NewsItem> items) {
        Set<String> seen = new HashSet<>();
        List<NewsItem> unique = new ArrayList<>();
        for (NewsItem item : items) {
            String key = item.link == null ? item.title : item.link;
            if (key != null && seen.add(key)) {
                unique.add(item);
            }
        }
        Collections.sort(unique, new Comparator<NewsItem>() {
            @Override
            public int compare(NewsItem a, NewsItem b) {
                return Long.compare(rank(b), rank(a));
            }
        });
        if (unique.size() > MAX_ITEMS) {
            return new ArrayList<>(unique.subList(0, MAX_ITEMS));
        }
        return unique;
    }

    private static long rank(NewsItem item) {
        return item.publishedAt + (item.aggregated ? 0L : DIRECT_SOURCE_BONUS_MS);
    }

    private List<NewsItem> fetchFeed(FeedSource source) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(source.url);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(PER_FEED_TIMEOUT_MS);
            connection.setReadTimeout(PER_FEED_TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", "NabdTech/1.1 (Android)");
            connection.setRequestProperty("Accept-Encoding", "gzip");
            connection.setInstanceFollowRedirects(true);
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                return Collections.emptyList();
            }
            InputStream stream = connection.getInputStream();
            if ("gzip".equalsIgnoreCase(connection.getContentEncoding())) {
                stream = new GZIPInputStream(stream);
            }
            String body = readAll(stream);
            List<NewsItem> parsed = FeedParser.parse(body, source);
            if (!source.usesItemSource) {
                return parsed;
            }
            // Aggregated topic feeds carry general news too; keep only stories that
            // land in one of the tabs, so a crime story never shows in a tech app.
            List<NewsItem> onTopic = new ArrayList<>();
            for (NewsItem item : parsed) {
                if (Categories.isOnTopic(item)) {
                    onTopic.add(item);
                }
            }
            return onTopic;
        } catch (Exception e) {
            return Collections.emptyList();
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readAll(InputStream stream) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        try {
            while ((read = stream.read(buffer)) > 0) {
                out.write(buffer, 0, read);
                if (out.size() > 4 * 1024 * 1024) {
                    break;
                }
            }
        } finally {
            stream.close();
        }
        return out.toString("UTF-8");
    }

    private List<NewsItem> readCache() {
        List<NewsItem> items = new ArrayList<>();
        if (!cacheFile.exists()) {
            return items;
        }
        FileInputStream in = null;
        try {
            in = new FileInputStream(cacheFile);
            String text = readAll(in);
            JSONArray array = new JSONArray(text);
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.optJSONObject(i);
                if (object == null) {
                    continue;
                }
                NewsItem item = new NewsItem(
                        object.optString("t"),
                        object.optString("l"),
                        object.optString("s"),
                        object.optLong("d"),
                        object.optString("i", null),
                        object.optString("h", "all"),
                        object.optBoolean("a", false)
                );
                item.outletHost = object.optString("o", null);
                items.add(item);
            }
        } catch (Exception ignored) {
            items.clear();
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                    // nothing to do
                }
            }
        }
        return items;
    }

    private void writeCache(List<NewsItem> items) {
        try {
            JSONArray array = new JSONArray();
            for (NewsItem item : items) {
                JSONObject object = new JSONObject();
                object.put("t", item.title);
                object.put("l", item.link);
                object.put("s", item.source);
                object.put("d", item.publishedAt);
                object.put("h", item.hint);
                object.put("a", item.aggregated);
                if (item.outletHost != null) {
                    object.put("o", item.outletHost);
                }
                if (item.imageUrl != null) {
                    object.put("i", item.imageUrl);
                }
                array.put(object);
            }
            FileOutputStream out = new FileOutputStream(cacheFile);
            try {
                out.write(array.toString().getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
            // cache is best effort
        }
    }
}
