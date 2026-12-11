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

/** Fetches all feeds in parallel, merges them newest first and keeps the last result on disk. */
public final class FeedRepository {

    public interface Callback {
        void onLoaded(List<NewsItem> items, boolean fromCache, int sourcesOk, String error);
    }

    private static final int MAX_ITEMS = 120;
    private static final int PER_FEED_TIMEOUT_MS = 15000;

    private final File cacheFile;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService orchestration = Executors.newSingleThreadExecutor();

    public FeedRepository(Context context) {
        this.cacheFile = new File(context.getFilesDir(), "news_cache.json");
    }

    public void loadCached(final Callback callback) {
        orchestration.execute(new Runnable() {
            @Override
            public void run() {
                final List<NewsItem> cached = readCache();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!cached.isEmpty()) {
                            callback.onLoaded(cached, true, 0, null);
                        }
                    }
                });
            }
        });
    }

    public void refresh(final Callback callback) {
        orchestration.execute(new Runnable() {
            @Override
            public void run() {
                ExecutorService workers = Executors.newFixedThreadPool(5);
                List<Callable<List<NewsItem>>> tasks = new ArrayList<>();
                for (final FeedSource source : FeedSource.ALL) {
                    tasks.add(new Callable<List<NewsItem>>() {
                        @Override
                        public List<NewsItem> call() {
                            return fetchFeed(source);
                        }
                    });
                }

                List<NewsItem> merged = new ArrayList<>();
                int sourcesOk = 0;
                try {
                    List<Future<List<NewsItem>>> results =
                            workers.invokeAll(tasks, 45, TimeUnit.SECONDS);
                    for (Future<List<NewsItem>> future : results) {
                        try {
                            List<NewsItem> items = future.get();
                            if (items != null && !items.isEmpty()) {
                                merged.addAll(items);
                                sourcesOk++;
                            }
                        } catch (Exception ignored) {
                            // skip this feed
                        }
                    }
                } catch (Exception ignored) {
                    // fall through with whatever arrived
                }
                workers.shutdownNow();

                merged = dedupeAndSort(merged);
                if (!merged.isEmpty()) {
                    writeCache(merged);
                }
                final List<NewsItem> result = merged;
                final int ok = sourcesOk;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onLoaded(result, false, ok,
                                result.isEmpty() ? "no feed could be reached" : null);
                    }
                });
            }
        });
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
                return Long.compare(b.publishedAt, a.publishedAt);
            }
        });
        if (unique.size() > MAX_ITEMS) {
            return new ArrayList<>(unique.subList(0, MAX_ITEMS));
        }
        return unique;
    }

    private List<NewsItem> fetchFeed(FeedSource source) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(source.url);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(PER_FEED_TIMEOUT_MS);
            connection.setReadTimeout(PER_FEED_TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", "NabdTech/1.0 (Android)");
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
            return FeedParser.parse(body, source);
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
                items.add(new NewsItem(
                        object.optString("t"),
                        object.optString("l"),
                        object.optString("s"),
                        object.optLong("d"),
                        object.optString("i", null)
                ));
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
