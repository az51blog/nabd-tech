package com.mrmaba.technews;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the picture that belongs to the story, not the site's logo.
 *
 * Order: what the page declares about itself (og:image, twitter:image, image_src,
 * JSON-LD), then the largest real image inside the article body, reading lazy-load
 * attributes as well as src. Logos, icons, sprites, avatars, SVGs and tracking
 * pixels are skipped, and so is anything declared narrower than 300px.
 *
 * Plain JDK code so the same class runs on the phone and in a desktop test.
 */
public final class PageImage {

    /** The image and where it came from, for the debug log. */
    public static final class Result {
        public final String url;
        public final String source;

        Result(String url, String source) {
            this.url = url;
            this.source = source;
        }
    }

    private static final Pattern META = Pattern.compile("<meta\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern LINK = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR = Pattern.compile(
            "([a-zA-Z_:][-a-zA-Z0-9_:.]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))");
    private static final Pattern LD_JSON = Pattern.compile(
            "<script[^>]+application/ld\\+json[^>]*>(.*?)</script>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern IMG = Pattern.compile("<img\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ARTICLE = Pattern.compile(
            "<(article|main)\\b.*?</\\1>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final String[] IMAGE_KEYS = {
            "src", "data-src", "data-original", "data-lazy-src", "data-lazy", "data-url",
            "data-echo", "data-img", "data-image", "data-thumb"
    };
    private static final String[] BAD_WORDS = {
            "logo", "icon", "sprite", "avatar", "pixel", "spacer", "blank.", "1x1", "gravatar",
            "placeholder", "favicon", "badge", "watermark", "emoji", "flag-", "share-",
            "close", "arrow", "btn", "button", "menu", "search", "loading", "spinner",
            "default", "no-image", "noimage", "missing", "grey.", "gray."
    };

    private PageImage() {
    }

    public static Result find(String html, String pageUrl) {
        if (html == null) {
            return new Result(null, "empty-page");
        }
        String declared = declared(html, pageUrl);
        if (declared != null) {
            return new Result(declared, "declared");
        }
        String jsonLd = jsonLd(html, pageUrl);
        if (jsonLd != null) {
            return new Result(jsonLd, "json-ld");
        }
        Result inArticle = largestIn(html, pageUrl, true);
        if (inArticle != null) {
            return inArticle;
        }
        Result anywhere = largestIn(html, pageUrl, false);
        if (anywhere != null) {
            return anywhere;
        }
        return new Result(null, "none-found");
    }

    /** og:image, twitter:image, itemprop image and rel=image_src, in that order. */
    private static String declared(String html, String pageUrl) {
        String[] wanted = {
                "og:image:secure_url", "og:image:url", "og:image",
                "twitter:image:src", "twitter:image"
        };
        for (String key : wanted) {
            Matcher meta = META.matcher(html);
            while (meta.find()) {
                String tag = meta.group();
                String property = attr(tag, "property");
                if (property == null) {
                    property = attr(tag, "name");
                }
                if (property == null || !property.equalsIgnoreCase(key)) {
                    continue;
                }
                String content = attr(tag, "content");
                String url = absolute(content, pageUrl);
                if (url != null && !isJunk(url)) {
                    return url;
                }
            }
        }
        Matcher link = LINK.matcher(html);
        while (link.find()) {
            String tag = link.group();
            String rel = attr(tag, "rel");
            if (rel == null || !rel.toLowerCase(Locale.ROOT).contains("image_src")) {
                continue;
            }
            String url = absolute(attr(tag, "href"), pageUrl);
            if (url != null && !isJunk(url)) {
                return url;
            }
        }
        Matcher item = META.matcher(html);
        while (item.find()) {
            String tag = item.group();
            String prop = attr(tag, "itemprop");
            if (prop == null || !prop.equalsIgnoreCase("image")) {
                continue;
            }
            String url = absolute(attr(tag, "content"), pageUrl);
            if (url != null && !isJunk(url)) {
                return url;
            }
        }
        return null;
    }

    /** The image field of a schema.org block, which many news sites fill and og:image misses. */
    private static String jsonLd(String html, String pageUrl) {
        Matcher block = LD_JSON.matcher(html);
        while (block.find()) {
            String json = block.group(1);
            Matcher image = Pattern.compile("\"image\"\\s*:\\s*(\"[^\"]+\"|\\{[^}]*\\}|\\[[^\\]]*\\])",
                    Pattern.CASE_INSENSITIVE).matcher(json);
            while (image.find()) {
                Matcher url = Pattern.compile("\"(https?://[^\"]+)\"").matcher(image.group(1));
                while (url.find()) {
                    String candidate = url.group(1);
                    if (!isJunk(candidate)) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    /**
     * The biggest image in the article body (or anywhere, as a last try), measured by
     * declared size where the page gives one.
     */
    public static Result largestImage(String html, String pageUrl, boolean articleOnly) {
        return largestIn(html, pageUrl, articleOnly);
    }

    /** Names that publishers give the picture they put on everything. */
    public static boolean isLikelyDefault(String url) {
        if (url == null) {
            return true;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        String[] words = {"logo", "default", "share", "brand", "og-default", "fallback", "site-image",
                "site_image", "placeholder", "banner-default", "social-default"};
        for (String word : words) {
            if (lower.contains(word)) {
                return true;
            }
        }
        return false;
    }

    private static Result largestIn(String html, String pageUrl, boolean articleOnly) {
        String scope = html;
        if (articleOnly) {
            Matcher article = ARTICLE.matcher(html);
            if (!article.find()) {
                return null;
            }
            scope = article.group();
            if (countParagraphs(scope) < 2) {
                return null;
            }
        }
        Matcher img = IMG.matcher(scope);
        String best = null;
        int bestScore = -1;
        while (img.find()) {
            String tag = img.group();
            String src = sourceOf(tag, pageUrl);
            if (src == null) {
                continue;
            }
            int width = intAttr(tag, "width");
            if (width > 0 && width < 300) {
                continue;
            }
            if (width <= 0 && isJunk(src)) {
                continue;
            }
            int score = width;
            if (score <= 0) {
                score = 300;
            }
            if (score > bestScore) {
                bestScore = score;
                best = src;
            }
        }
        return best == null ? null : new Result(best, articleOnly ? "article-image" : "page-image");
    }

    private static int countParagraphs(String html) {
        int count = 0;
        Matcher p = Pattern.compile("<p\\b", Pattern.CASE_INSENSITIVE).matcher(html);
        while (p.find() && count < 3) {
            count++;
        }
        return count;
    }

    /** src, then the lazy-load attributes, then the first srcset candidate. */
    private static String sourceOf(String tag, String pageUrl) {
        for (String key : IMAGE_KEYS) {
            String value = attr(tag, key);
            String url = absolute(value, pageUrl);
            if (url != null && !isJunk(url)) {
                return url;
            }
        }
        for (String key : new String[]{"srcset", "data-srcset"}) {
            String value = attr(tag, key);
            if (value == null || value.isEmpty()) {
                continue;
            }
            String first = value.split(",")[0].trim().split("\\s+")[0];
            String url = absolute(first, pageUrl);
            if (url != null && !isJunk(url)) {
                return url;
            }
        }
        return null;
    }

    private static int intAttr(String tag, String name) {
        String value = attr(tag, name);
        if (value == null) {
            return 0;
        }
        try {
            return (int) Double.parseDouble(value.replaceAll("[^0-9.]", ""));
        } catch (Exception e) {
            return 0;
        }
    }

    static String attr(String tag, String name) {
        Matcher matcher = ATTR.matcher(tag);
        while (matcher.find()) {
            if (matcher.group(1).equalsIgnoreCase(name)) {
                String value = matcher.group(3) != null ? matcher.group(3)
                        : matcher.group(4) != null ? matcher.group(4) : matcher.group(5);
                return value;
            }
        }
        return null;
    }

    /** True for the things that are never the story's picture. */
    static boolean isJunk(String url) {
        if (url == null || url.isEmpty()) {
            return true;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:") || lower.startsWith("javascript:")) {
            return true;
        }
        if (lower.endsWith(".svg") || lower.contains(".svg?")) {
            return true;
        }
        for (String bad : BAD_WORDS) {
            if (lower.contains(bad)) {
                return true;
            }
        }
        return false;
    }

    public static String absolute(String url, String pageUrl) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        String cleaned = url.trim();
        if (cleaned.isEmpty() || cleaned.length() > 900) {
            return null;
        }
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:") || lower.startsWith("javascript:") || lower.startsWith("#")) {
            return null;
        }
        // A template fragment is not a URL.
        if (cleaned.contains("'") || cleaned.contains("\"") || cleaned.contains("+")
                || cleaned.contains("{") || cleaned.contains("}") || cleaned.contains(" ")
                || cleaned.contains("\\")) {
            return null;
        }
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return cleaned;
        }
        try {
            java.net.URL base = new java.net.URL(pageUrl);
            if (cleaned.startsWith("//")) {
                return base.getProtocol() + ":" + cleaned;
            }
            if (cleaned.startsWith("/")) {
                return base.getProtocol() + "://" + base.getHost() + cleaned;
            }
            String path = base.getPath() == null ? "/" : base.getPath();
            int slash = path.lastIndexOf('/');
            String dir = slash >= 0 ? path.substring(0, slash + 1) : "/";
            return base.getProtocol() + "://" + base.getHost() + dir + cleaned;
        } catch (Exception e) {
            return null;
        }
    }

    /** Kept for callers that only want the address. */
    public static String first(String html, String pageUrl) {
        return find(html, pageUrl).url;
    }
}
