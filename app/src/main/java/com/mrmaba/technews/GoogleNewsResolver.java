package com.mrmaba.technews;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * Finds the publisher address behind a Google News headline link.
 *
 * Google serves its own page for those links and hands over to the publisher with a
 * script. The handover uses the same endpoint this class calls: read the signing
 * parameters off the article page, then exchange them for the real address.
 *
 * The article id is read from the /rss/articles/ page the feed already links to,
 * because /articles/ answers Google's bot check with 429 from many networks while
 * /rss/articles/ answers normally.
 *
 * No Android classes here on purpose, so the whole path can be run and tested on a
 * desktop JDK as well as on the phone.
 */
public final class GoogleNewsResolver {

    public static final String UA = "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    private static final Pattern SG = Pattern.compile("data-n-a-sg=\"([^\"]+)\"");
    private static final Pattern TS = Pattern.compile("data-n-a-ts=\"(\\d+)\"");
    private static final Pattern RESULT = Pattern.compile("garturlres\\\\?\",\\\\?\"(https?://[^\"\\\\]+)");
    private static final Pattern ANY_URL = Pattern.compile("\"(https?://[^\"]+)\"");

    private GoogleNewsResolver() {
    }

    /** The address and, when it failed, why. */
    public static final class Result {
        public final String url;
        public final String reason;

        Result(String url, String reason) {
            this.url = url;
            this.reason = reason;
        }
    }

    public static boolean looksLikeGoogleNews(String url) {
        return url != null && url.contains("news.google.com/") && url.contains("/articles/");
    }

    /** The opaque article id inside a Google News link. */
    public static String articleId(String link) {
        if (link == null) {
            return null;
        }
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
        return id.isEmpty() ? null : id;
    }

    /** The form body Google's own page posts. Field order and the count of nulls matter. */
    static String buildBody(String id, long ts, String sg) {
        String inner = "[\"garturlreq\",[[\"X\",\"X\",[\"X\",\"X\"],null,null,1,1,\"EG:ar\",null,1,"
                + "null,null,null,null,null,0,1],\"X\",\"X\",1,[1,1,1],1,1,null,0,0,null,0],\""
                + id + "\"," + ts + ",\"" + sg + "\"]";
        String freq = "[[[\"Fbv4je\"," + jsonString(inner) + "]]]";
        try {
            return "f.req=" + URLEncoder.encode(freq, "UTF-8");
        } catch (Exception e) {
            return "f.req=" + freq;
        }
    }

    static String jsonString(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 8);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\');
            }
            sb.append(c);
        }
        sb.append('"');
        return sb.toString();
    }

    public static Result resolve(String link) {
        String id = articleId(link);
        if (id == null) {
            return new Result(null, "not-a-google-link");
        }
        String[] pages = new String[]{
                link,
                "https://news.google.com/articles/" + id
        };
        String lastReason = "no-params";
        for (String page : pages) {
            String html = fetch(page, 1500000);
            if (html == null) {
                lastReason = "page-failed";
                continue;
            }
            Matcher sg = SG.matcher(html);
            Matcher ts = TS.matcher(html);
            if (!sg.find() || !ts.find()) {
                lastReason = "no-signing-params";
                continue;
            }
            String body = buildBody(id, Long.parseLong(ts.group(1)), sg.group(1));
            String response = post("https://news.google.com/_/DotsSplashUi/data/batchexecute", body);
            if (response == null) {
                lastReason = "handover-failed";
                continue;
            }
            Matcher result = RESULT.matcher(response);
            if (result.find()) {
                return new Result(result.group(1), "ok");
            }
            Matcher any = ANY_URL.matcher(response);
            while (any.find()) {
                String url = any.group(1);
                if (!url.contains("google.com") && !url.contains("gstatic.com")) {
                    return new Result(url, "ok-loose");
                }
            }
            lastReason = "no-url-in-response";
        }
        return new Result(null, lastReason);
    }

    public static String fetch(String url, int limit) {
        for (int attempt = 0; attempt < 2; attempt++) {
            String body = fetchOnce(url, limit);
            if (body != null) {
                return body;
            }
            try {
                Thread.sleep(700);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    private static String fetchOnce(String url, int limit) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
            connection.setRequestProperty("Accept-Language", "ar,en;q=0.8");
            connection.setRequestProperty("Accept-Encoding", "gzip");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 400) {
                return null;
            }
            return read(connection, limit);
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String post(String url, String body) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            connection.setDoOutput(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
            connection.getOutputStream().write(body.getBytes("UTF-8"));
            int code = connection.getResponseCode();
            if (code < 200 || code >= 400) {
                return null;
            }
            return read(connection, 200000);
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String read(HttpURLConnection connection, int limit) throws Exception {
        InputStream stream = connection.getInputStream();
        if ("gzip".equalsIgnoreCase(connection.getContentEncoding())) {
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
        return out.toString("UTF-8");
    }
}
