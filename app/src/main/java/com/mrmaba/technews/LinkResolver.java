package com.mrmaba.technews;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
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
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Turns a headline link into the publisher's own address plus a preview image.
 *
 * Google News hides the publisher behind a scripted redirect, so a plain fetch of
 * that link only ever returns Google's own page. The redirect is resolved through
 * the same endpoint Google's page uses, then the publisher page is read once for
 * its og:image. Both results are cached on disk, so each link is resolved once.
 *
 * Nothing here blocks the list: rows ask, keep their placeholder, and get the
 * image when it arrives.
 */
public final class LinkResolver {

    public interface Callback {
        void onResolved(String link, String resolvedUrl, String imageUrl);
    }

    private static final String UA = "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
    private static final int CONNECT_TIMEOUT = 8000;
    private static final int READ_TIMEOUT = 8000;
    private static final int MAX_PAGE_BYTES = 260 * 1024;
    private static final int MAX_CACHE_ENTRIES = 500;
    /** Each refresh resolves at most this many links, so a big list never turns into a download. */
    private static final int PER_REFRESH_BUDGET = 30;

    private static final Pattern OG_IMAGE = Pattern.compile(
            "<meta[^>]+(?:property|name)\\s*=\\s*[\"'](?:og:image(?::secure_url)?|twitter:image(?::src)?)[\"'][^>]*>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTENT_ATTR = Pattern.compile(
            "content\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern SG = Pattern.compile("data-n-a-sg=\"([^\"]+)\"");
    private static final Pattern TS = Pattern.compile("data-n-a-ts=\"(\\d+)\"");
    private static final Pattern GARTURL = Pattern.compile("garturlres\",\"(https?://[^\"]+)\"");

    private static LinkResolver instance;

    private final File cacheFile;
    private final Map<String, String[]> cache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> inFlight = new ConcurrentHashMap<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ConnectivityManager connectivity;
    private int budget = PER_REFRESH_BUDGET;

    private LinkResolver(Context context) {
        Context app = context.getApplicationContext();
        this.cacheFile = new File(app.getFilesDir(), "link_cache.json");
        this.connectivity = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        loadCache();
    }

    public static synchronized LinkResolver get(Context context) {
        if (instance == null) {
            instance = new LinkResolver(context);
        }
        return instance;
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
        // Reading the publisher page is a real download, so it waits for wifi.
        if (!onWifiOrUnmetered() || budget <= 0) {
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
        if (isGoogleNews(link)) {
            String direct = resolveGoogleNews(link);
            if (direct == null) {
                return null;
            }
            resolvedUrl = direct;
            pageUrl = direct;
        }
        String image = null;
        String html = fetchText(pageUrl);
        if (html != null) {
            image = firstImage(html, pageUrl);
        }
        return new String[]{resolvedUrl, image};
    }

    private static boolean isGoogleNews(String url) {
        return url.contains("news.google.com/");
    }

    /**
     * Two calls, the same ones Google's own article page makes: read the signing
     * parameters off that page, then exchange them for the publisher address.
     */
    private String resolveGoogleNews(String link) {
        int idx = link.indexOf("/articles/");
        if (idx < 0) {
            return null;
        }
        String id = link.substring(idx + "/articles/".length());
        int cut = id.indexOf('?');
        if (cut >= 0) {
            id = id.substring(0, cut);
        }
        int slash = id.indexOf('/');
        if (slash > 0) {
            id = id.substring(0, slash);
        }
        if (id.isEmpty()) {
            return null;
        }
        String page = fetchText("https://news.google.com/articles/" + id);
        if (page == null) {
            return null;
        }
        Matcher sg = SG.matcher(page);
        Matcher ts = TS.matcher(page);
        if (!sg.find() || !ts.find()) {
            return null;
        }
        try {
            JSONArray inner = new JSONArray();
            inner.put("garturlreq");
            JSONArray params = new JSONArray();
            params.put("X");
            params.put("X");
            params.put(new JSONArray().put("X").put("X"));
            params.put(JSONObject.NULL);
            params.put(JSONObject.NULL);
            params.put(1);
            params.put(1);
            params.put("EG:ar");
            params.put(JSONObject.NULL);
            params.put(1);
            for (int i = 0; i < 6; i++) {
                params.put(JSONObject.NULL);
            }
            params.put(0);
            params.put(1);
            inner.put(params);
            inner.put("X");
            inner.put("X");
            inner.put(1);
            inner.put(new JSONArray().put(1).put(1).put(1));
            inner.put(1);
            inner.put(1);
            inner.put(JSONObject.NULL);
            inner.put(0);
            inner.put(0);
            inner.put(JSONObject.NULL);
            inner.put(0);
            inner.put(id);
            inner.put(Long.parseLong(ts.group(1)));
            inner.put(sg.group(1));

            JSONArray call = new JSONArray().put("Fbv4je").put(inner.toString());
            JSONArray freq = new JSONArray().put(new JSONArray().put(call));
            String body = "f.req=" + URLEncoder.encode(freq.toString(), "UTF-8");

            HttpURLConnection connection = (HttpURLConnection) new URL(
                    "https://news.google.com/_/DotsSplashUi/data/batchexecute").openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT);
            connection.setReadTimeout(READ_TIMEOUT);
            connection.setDoOutput(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            connection.getOutputStream().write(body.getBytes("UTF-8"));
            String response = readAll(connection, MAX_PAGE_BYTES);
            connection.disconnect();
            if (response == null) {
                return null;
            }
            int split = response.indexOf("\n\n");
            String json = split >= 0 ? response.substring(split + 2) : response;
            try {
                JSONArray outer = new JSONArray(json);
                for (int i = 0; i < outer.length(); i++) {
                    JSONArray row = outer.optJSONArray(i);
                    if (row == null || row.length() < 3) {
                        continue;
                    }
                    String payload = row.optString(2, null);
                    if (payload == null || payload.isEmpty()) {
                        continue;
                    }
                    JSONArray parsed = new JSONArray(payload);
                    String url = parsed.optString(1, null);
                    if (url != null && url.startsWith("http")) {
                        return url;
                    }
                }
            } catch (Exception ignored) {
                // fall through to the plain pattern below
            }
            Matcher matcher = GARTURL.matcher(response);
            if (matcher.find()) {
                return matcher.group(1);
            }
        } catch (Exception ignored) {
            // no resolution is better than a wrong one
        }
        return null;
    }

    /** First og:image or twitter:image on the page, made absolute. */
    static String firstImage(String html, String pageUrl) {
        Matcher meta = OG_IMAGE.matcher(html);
        while (meta.find()) {
            Matcher content = CONTENT_ATTR.matcher(meta.group());
            if (!content.find()) {
                continue;
            }
            String url = absolute(content.group(1).trim(), pageUrl);
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    static String absolute(String url, String pageUrl) {
        if (url == null || url.isEmpty() || url.length() > 600) {
            return null;
        }
        String lower = url.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("data:") || lower.startsWith("javascript:")) {
            return null;
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return url;
        }
        try {
            URL base = new URL(pageUrl);
            if (url.startsWith("//")) {
                return base.getProtocol() + ":" + url;
            }
            if (url.startsWith("/")) {
                return base.getProtocol() + "://" + base.getHost() + url;
            }
            String path = base.getPath();
            int slash = path.lastIndexOf('/');
            String dir = slash >= 0 ? path.substring(0, slash + 1) : "/";
            return base.getProtocol() + "://" + base.getHost() + dir + url;
        } catch (Exception e) {
            return null;
        }
    }

    private String fetchText(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT);
            connection.setReadTimeout(READ_TIMEOUT);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml");
            connection.setRequestProperty("Accept-Language", "ar,en;q=0.8");
            connection.setRequestProperty("Accept-Encoding", "gzip");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 400) {
                return null;
            }
            return readAll(connection, MAX_PAGE_BYTES);
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readAll(HttpURLConnection connection, int limit) throws Exception {
        InputStream stream = connection.getInputStream();
        String encoding = connection.getContentEncoding();
        if ("gzip".equalsIgnoreCase(encoding)) {
            stream = new GZIPInputStream(stream);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        try {
            while ((read = stream.read(buffer)) > 0) {
                out.write(buffer, 0, read);
                if (out.size() >= limit) {
                    break;
                }
            }
        } finally {
            stream.close();
        }
        String charset = "UTF-8";
        String contentType = connection.getContentType();
        if (contentType != null) {
            int marker = contentType.toLowerCase(java.util.Locale.ROOT).indexOf("charset=");
            if (marker >= 0) {
                charset = contentType.substring(marker + 8).split(";")[0].trim();
            }
        }
        try {
            return out.toString(charset);
        } catch (Exception e) {
            return out.toString("UTF-8");
        }
    }

    private boolean onWifiOrUnmetered() {
        if (connectivity == null) {
            return true;
        }
        try {
            Network network = connectivity.getActiveNetwork();
            if (network == null) {
                return false;
            }
            NetworkCapabilities caps = connectivity.getNetworkCapabilities(network);
            if (caps == null) {
                return false;
            }
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                return true;
            }
            return !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        } catch (Exception e) {
            return false;
        }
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
                if (out.size() > 2 * 1024 * 1024) {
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
