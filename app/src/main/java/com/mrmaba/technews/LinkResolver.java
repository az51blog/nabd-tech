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
 * Turns a headline link into the publisher's own address plus a preview image.
 *
 * Google News hides the publisher behind a scripted redirect, so the link is
 * resolved through Google's own handover endpoint first, then the publisher page is
 * read once for its og:image. Both results are cached on disk, so each link is
 * resolved once and never again.
 *
 * Everything here is plain HTTP: the blocklist and the article reader never see
 * these requests, so no substitution or blocking can touch a thumbnail.
 *
 * Nothing blocks the list. A row asks, keeps its placeholder, and gets its picture
 * when it arrives. Every failure is recorded with its reason for the debug screen.
 */
public final class LinkResolver {

    public interface Callback {
        void onResolved(String link, String resolvedUrl, String imageUrl);
    }

    private static final String TAG = "NabdThumbs";
    private static final int MAX_CACHE_ENTRIES = 600;
    private static final int MAX_PAGE_BYTES = 400 * 1024;
    /** Each refresh resolves at most this many links. */
    private static final int PER_REFRESH_BUDGET = 40;
    /** A link that failed is not tried again for this long. */
    private static final long FAILURE_BACKOFF_MS = 10L * 60 * 1000;
    private static final int MAX_LOG_LINES = 40;

    private static LinkResolver instance;
    private static final LinkedList<String> DEBUG_LOG = new LinkedList<>();

    private final File cacheFile;
    private final Map<String, String[]> cache = new ConcurrentHashMap<>();
    private final Map<String, Long> failedAt = new ConcurrentHashMap<>();
    private final Map<String, Boolean> inFlight = new ConcurrentHashMap<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private int budget = PER_REFRESH_BUDGET;

    private LinkResolver(Context context) {
        this.cacheFile = new File(context.getApplicationContext().getFilesDir(), "link_cache.json");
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
        synchronized (DEBUG_LOG) {
            return new ArrayList<>(DEBUG_LOG);
        }
    }

    static void note(String line) {
        String stamped = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new Date())
                + "  " + line;
        Log.d(TAG, stamped);
        synchronized (DEBUG_LOG) {
            DEBUG_LOG.addFirst(stamped);
            while (DEBUG_LOG.size() > MAX_LOG_LINES) {
                DEBUG_LOG.removeLast();
            }
        }
    }

    /** Called on every refresh so a long session cannot keep resolving in the background. */
    public void startRefresh() {
        budget = PER_REFRESH_BUDGET;
    }

    /** {resolvedUrl, imageUrl} or null when this link has never been resolved. */
    public String[] cached(String link) {
        return link == null ? null : cache.get(link);
    }

    public void request(final String link, final Callback callback) {
        if (link == null || link.isEmpty()) {
            return;
        }
        String[] known = cache.get(link);
        if (known != null) {
            callback.onResolved(link, known[0], known[1]);
            return;
        }
        if (inFlight.containsKey(link)) {
            return;
        }
        Long failed = failedAt.get(link);
        if (failed != null && System.currentTimeMillis() - failed < FAILURE_BACKOFF_MS) {
            return;
        }
        if (budget <= 0) {
            return;
        }
        budget--;
        inFlight.put(link, Boolean.TRUE);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                final String[] result = resolve(link);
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
                        callback.onResolved(link, result[0], result[1]);
                    }
                });
            }
        });
    }

    private String[] resolve(String link) {
        String pageUrl = link;
        String resolvedUrl = link;
        if (GoogleNewsResolver.looksLikeGoogleNews(link)) {
            GoogleNewsResolver.Result handover = GoogleNewsResolver.resolve(link);
            if (handover.url == null) {
                note("resolve failed (" + handover.reason + "): " + shorten(link));
                return null;
            }
            resolvedUrl = handover.url;
            pageUrl = handover.url;
            note("resolved (" + handover.reason + "): " + hostOf(resolvedUrl));
        }
        String image = null;
        String html = GoogleNewsResolver.fetch(pageUrl, MAX_PAGE_BYTES);
        if (html == null) {
            note("page fetch failed: " + hostOf(pageUrl));
        } else {
            image = PageImage.find(html, pageUrl);
            if (image == null) {
                note("no preview image on: " + hostOf(pageUrl));
            } else {
                note("image ok: " + hostOf(image));
            }
        }
        return new String[]{resolvedUrl, image};
    }

    private static String hostOf(String url) {
        String host = BlockList.hostOf(url);
        return host == null ? shorten(url) : host;
    }

    private static String shorten(String url) {
        if (url == null) {
            return "null";
        }
        return url.length() > 70 ? url.substring(0, 70) + "..." : url;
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
                cache.put(key, new String[]{value.optString(0, ""), value.optString(1, "")});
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
                root.put(entry.getKey(), new JSONArray().put(entry.getValue()[0]).put(entry.getValue()[1]));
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
