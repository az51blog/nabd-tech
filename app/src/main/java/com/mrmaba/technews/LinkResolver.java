package com.mrmaba.technews;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Turns a headline link into the publisher's own address plus a picture of the story.
 *
 * Order of work for an aggregated headline:
 * 1. fetch Google's own page for the link, which carries both the signing parameters
 *    for the publisher handover and a cached thumbnail of the story's photo;
 * 2. hand the link over to the publisher and read that page for its og:image, JSON-LD
 *    image or the largest picture in the article body;
 * 3. if the handover fails, keep Google's thumbnail of the same story, which is a
 *    picture of the story and not the outlet's logo.
 *
 * The outlet logo is only ever used when a story genuinely has no picture.
 *
 * Everything here is plain HTTP: the blocklist and the article reader never see these
 * requests. Nothing blocks the list: a row asks, keeps its placeholder, and gets its
 * picture when it arrives. Every attempt is logged for the debug screen.
 */
public final class LinkResolver {

    public interface Callback {
        void onResolved(String link, String resolvedUrl, String imageUrl, String summary);
    }

    private static final String TAG = "NabdThumbs";
    private static final String CACHE_FILE = "link_cache7.json";
    private static final int MAX_CACHE_ENTRIES = 600;
    private static final int MAX_PAGE_BYTES = 320 * 1024;
    /** Google's own article page is about 640KB and the handover parameters sit deep in it. */
    private static final int GOOGLE_PAGE_BYTES = 1600 * 1024;
    private static final int PER_REFRESH_BUDGET = 40;
    /** A link that produced nothing at all is retried after this long. */
    private static final long FAILURE_BACKOFF_MS = 5L * 60 * 1000;
    /** A story whose publisher was found but that had no picture is re-checked after this. */
    private static final long IMAGE_RETRY_MS = 30L * 1000;
    private static final int MAX_LOG_LINES = 40;

    private static LinkResolver instance;

    private final File cacheFile;
    /** link -> {publisherUrl, imageUrl, timestamp} */
    private final Map<String, String[]> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> failedAt = new ConcurrentHashMap<>();
    /** The last picture each outlet declared, so a repeated one is recognised as a default. */
    private final Map<String, String> declaredByHost = new ConcurrentHashMap<>();
    private final Map<String, Boolean> inFlight = new ConcurrentHashMap<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private int budget = PER_REFRESH_BUDGET;

    private LinkResolver(Context context) {
        this.cacheFile = new File(context.getApplicationContext().getFilesDir(), CACHE_FILE);
        loadCache();
        note("cache loaded: " + cache.size() + " links");
    }

    public static synchronized LinkResolver get(Context context) {
        if (instance == null) {
            instance = new LinkResolver(context);
        }
        return instance;
    }

    /** Newest first, for the debug screen. */
    public static List<String> debugLog() {
        return ThumbLog.lines();
    }

    static void note(String line) {
        ThumbLog.add(line);
    }

    /** Drops every remembered answer so the next refresh resolves the list again. */
    public void clearCache() {
        cache.clear();
        failedAt.clear();
        try {
            cacheFile.delete();
        } catch (Exception ignored) {
            // nothing to do
        }
        note("cache cleared by hand");
    }

    public void startRefresh() {
        budget = PER_REFRESH_BUDGET;
    }

    /** {resolvedUrl, imageUrl, timestamp} or null when this link has never been seen. */
    public String[] cached(String link) {
        return link == null ? null : cache.get(link);
    }

    public void request(final String link, final String title, final Callback callback) {
        if (link == null || link.isEmpty()) {
            return;
        }
        String[] known = cache.get(link);
        if (known != null && known[1] != null && !known[1].isEmpty()) {
            callback.onResolved(link, known[0], known[1], known.length > 3 ? known[3] : "");
            return;
        }
        if (known != null && System.currentTimeMillis() - stamp(known) < IMAGE_RETRY_MS) {
            // A recent look found no picture; leave the logo in place for now.
            return;
        }
        if (inFlight.containsKey(link) || budget <= 0) {
            return;
        }
        Long failed = failedAt.get(link);
        if (failed != null && System.currentTimeMillis() - failed < FAILURE_BACKOFF_MS) {
            return;
        }
        budget--;
        inFlight.put(link, Boolean.TRUE);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                final String[] result = resolve(link, known, title);
                inFlight.remove(link);
                if (result == null) {
                    failedAt.put(link, System.currentTimeMillis());
                    return;
                }
                cache.put(link, result);
                saveCache();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onResolved(link, result[0], result[1], result[3]);
                    }
                });
            }
        });
    }

    private String[] resolve(String link, String[] known, String title) {
        try {
            return resolveInner(link, known, title);
        } catch (Throwable t) {
            // Whatever a page, a regex or a bad URL does, it stays inside this row.
            note("resolve crashed " + t.getClass().getSimpleName() + ": " + shorten(link));
            return null;
        }
    }

    private String[] resolveInner(String link, String[] known, String title) {
        String publisher = known != null && known[0] != null && !known[0].isEmpty() ? known[0] : link;
        String image = null;
        String summary = "";
        String source = "none";

        if (GoogleNewsResolver.looksLikeGoogleNews(link)) {
            String googlePage = GoogleNewsResolver.fetch(link, GOOGLE_PAGE_BYTES);
            if (googlePage != null) {
                GoogleNewsResolver.Result handover = GoogleNewsResolver.resolveFromPage(
                        googlePage, GoogleNewsResolver.articleId(link));
                if (handover.url != null) {
                    publisher = handover.url;
                } else {
                    note("handover failed (" + handover.reason + "): " + shorten(link));
                }
            } else {
                note("google page failed: " + shorten(link));
            }
            if (!publisher.equals(link)) {
                GoogleNewsResolver.Page page = GoogleNewsResolver.fetchPage(publisher, MAX_PAGE_BYTES);
                if (page.body != null) {
                    summary = Summary.of(page.body, title);
                    PageImage.Result found = PageImage.find(page.body, publisher);
                    String host = hostOf(publisher);
                    if (found.url != null) {
                        String previous = declaredByHost.get(host);
                        boolean repeated = previous != null && previous.equals(found.url);
                        boolean named = PageImage.isLikelyDefault(found.url);
                        if (repeated || named) {
                            // The same picture for a second story from one outlet is the
                            // outlet's default artwork, not a photo of this story.
                            note("default image rejected (" + (repeated ? "repeat" : "name") + "): " + host);
                            declaredByHost.put(host, found.url);
                            PageImage.Result body = PageImage.largestImage(page.body, publisher, true);
                            if (body.url != null && !body.url.equals(found.url)) {
                                image = body.url;
                                source = "article-image";
                            } else {
                                note("no story photo behind the default: " + host);
                            }
                        } else {
                            declaredByHost.put(host, found.url);
                            image = found.url;
                            source = found.source;
                        }
                    } else {
                        note("no image (" + found.source + "): " + host);
                    }
                } else {
                    note("publisher http " + page.code + ": " + hostOf(publisher));
                }
            }
        } else {
            GoogleNewsResolver.Page page = GoogleNewsResolver.fetchPage(publisher, MAX_PAGE_BYTES);
            if (page.body != null) {
                summary = Summary.of(page.body, title);
                PageImage.Result found = PageImage.find(page.body, publisher);
                if (found.url != null) {
                    image = found.url;
                    source = found.source;
                } else {
                    note("no image (" + found.source + "): " + hostOf(publisher));
                }
            } else {
                note("page http " + page.code + ": " + hostOf(publisher));
            }
        }

        note((image == null ? "NO IMAGE" : "image " + source + " " + hostOf(image))
                + (summary.isEmpty() ? " | no summary" : " | summary " + summary.length() + "c")
                + " | " + hostOf(link));
        if (image == null && publisher.equals(link) && GoogleNewsResolver.looksLikeGoogleNews(link)) {
            return null;
        }
        return new String[]{publisher, image == null ? "" : image,
                String.valueOf(System.currentTimeMillis()), summary};
    }

    private static long stamp(String[] entry) {
        if (entry.length < 3 || entry[2] == null) {
            return 0L;
        }
        try {
            return Long.parseLong(entry[2]);
        } catch (Exception e) {
            return 0L;
        }
    }

    private static String hostOf(String url) {
        String host = BlockList.hostOf(url);
        return host == null ? shorten(url) : host;
    }

    private static String shorten(String url) {
        if (url == null) {
            return "null";
        }
        return url.length() > 60 ? url.substring(0, 60) + "..." : url;
    }

    private void loadCache() {
        FileInputStream in = null;
        try {
            if (!cacheFile.exists()) {
                return;
            }
            in = new FileInputStream(cacheFile);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
                if (out.size() > 3 * 1024 * 1024) {
                    break;
                }
            }
            JSONObject root = new JSONObject(out.toString("UTF-8"));
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONArray value = root.optJSONArray(key);
                if (value == null) {
                    continue;
                }
                cache.put(key, new String[]{value.optString(0, ""), value.optString(1, ""),
                        value.optString(2, "0"), value.optString(3, "")});
            }
        } catch (Exception ignored) {
            cache.clear();
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                    // nothing to do
                }
            }
        }
    }

    private void saveCache() {
        try {
            Map<String, String[]> trimmed = new LinkedHashMap<>();
            List<String> keys = new ArrayList<>(cache.keySet());
            int from = Math.max(0, keys.size() - MAX_CACHE_ENTRIES);
            for (int i = from; i < keys.size(); i++) {
                trimmed.put(keys.get(i), cache.get(keys.get(i)));
            }
            JSONObject root = new JSONObject();
            for (Map.Entry<String, String[]> entry : trimmed.entrySet()) {
                root.put(entry.getKey(), new JSONArray()
                        .put(entry.getValue()[0])
                        .put(entry.getValue()[1])
                        .put(entry.getValue()[2])
                        .put(entry.getValue().length > 3 ? entry.getValue()[3] : ""));
            }
            FileOutputStream out = new FileOutputStream(cacheFile);
            try {
                out.write(root.toString().getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
            // cache is best effort
        }
    }
}
