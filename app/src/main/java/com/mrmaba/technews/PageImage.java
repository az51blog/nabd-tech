package com.mrmaba.technews;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the preview image a publisher declares for its own page. Plain JDK code so
 * the same class runs on the phone and in a desktop test.
 */
public final class PageImage {

    private static final Pattern META = Pattern.compile(
            "<meta[^>]+(?:property|name)\\s*=\\s*[\"'](?:og:image(?::secure_url|:url)?|twitter:image(?::src)?)[\"'][^>]*>",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CONTENT = Pattern.compile(
            "content\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_IMG = Pattern.compile(
            "<img[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    private PageImage() {
    }

    /** The page's declared preview image, or the first large-looking image on it. */
    public static String find(String html, String pageUrl) {
        if (html == null) {
            return null;
        }
        Matcher meta = META.matcher(html);
        while (meta.find()) {
            Matcher content = CONTENT.matcher(meta.group());
            if (!content.find()) {
                continue;
            }
            String url = absolute(content.group(1).trim(), pageUrl);
            if (url != null) {
                return url;
            }
        }
        Matcher img = ANY_IMG.matcher(html);
        int seen = 0;
        while (img.find() && seen < 12) {
            seen++;
            String candidate = img.group(1);
            String lower = candidate.toLowerCase(Locale.ROOT);
            if (lower.contains("logo") || lower.contains("icon") || lower.contains("sprite")) {
                continue;
            }
            String url = absolute(candidate.trim(), pageUrl);
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    public static String absolute(String url, String pageUrl) {
        if (url == null || url.isEmpty() || url.length() > 800) {
            return null;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:") || lower.startsWith("javascript:") || lower.startsWith("#")) {
            return null;
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return url;
        }
        try {
            java.net.URL base = new java.net.URL(pageUrl);
            if (url.startsWith("//")) {
                return base.getProtocol() + ":" + url;
            }
            if (url.startsWith("/")) {
                return base.getProtocol() + "://" + base.getHost() + url;
            }
            String path = base.getPath() == null ? "/" : base.getPath();
            int slash = path.lastIndexOf('/');
            String dir = slash >= 0 ? path.substring(0, slash + 1) : "/";
            return base.getProtocol() + "://" + base.getHost() + dir + url;
        } catch (Exception e) {
            return null;
        }
    }
}
