package com.mrmaba.technews;

import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses RSS 2.0 and Atom into NewsItem list. Handles media:content, enclosure and inline images. */
public final class FeedParser {

    private static final Pattern IMG_TAG = Pattern.compile("<img[^>]+src=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAGS = Pattern.compile("<[^>]+>");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern IMAGE_EXT = Pattern.compile("\\.(jpg|jpeg|png|webp|gif)", Pattern.CASE_INSENSITIVE);

    private FeedParser() {
    }

    public static List<NewsItem> parse(String xml, FeedSource source) {
        List<NewsItem> out = new ArrayList<>();
        if (xml == null || xml.isEmpty()) {
            return out;
        }
        xml = sanitize(xml);
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
            parser.setInput(new StringReader(xml));

            boolean inItem = false;
            String title = null, link = null, date = null, image = null, summary = null, itemSource = null;
            String itemSourceUrl = null;
            String tag = null;
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                String name = parser.getName();
                String local = name == null ? "" : name;
                switch (event) {
                    case XmlPullParser.START_TAG:
                        if (local.equalsIgnoreCase("item") || local.equalsIgnoreCase("entry")) {
                            inItem = true;
                            title = null;
                            link = null;
                            date = null;
                            image = null;
                            summary = null;
                            itemSource = null;
                            itemSourceUrl = null;
                        } else if (inItem) {
                            if (local.equalsIgnoreCase("source") && itemSourceUrl == null) {
                                String declared = parser.getAttributeValue(null, "url");
                                if (declared != null && declared.startsWith("http")) {
                                    itemSourceUrl = declared;
                                }
                            }
                            if (local.equalsIgnoreCase("link") && link == null) {
                                String href = parser.getAttributeValue(null, "href");
                                if (href != null) {
                                    link = href;
                                }
                            } else if (local.equalsIgnoreCase("enclosure")
                                    || local.equalsIgnoreCase("thumbnail")
                                    || local.equalsIgnoreCase("content")) {
                                String url = parser.getAttributeValue(null, "url");
                                if (url == null) {
                                    url = parser.getAttributeValue(null, "href");
                                }
                                if (url != null && image == null && looksLikeImage(url)) {
                                    image = url;
                                }
                            }
                        }
                        tag = local;
                        break;
                    case XmlPullParser.TEXT:
                        if (inItem && tag != null) {
                            String text = parser.getText();
                            if (text != null) {
                                String trimmed = text.trim();
                                if (tag.equalsIgnoreCase("title") && title == null) {
                                    title = trimmed;
                                } else if (tag.equalsIgnoreCase("link") && link == null && trimmed.startsWith("http")) {
                                    link = trimmed;
                                } else if ((tag.equalsIgnoreCase("pubDate") || tag.equalsIgnoreCase("published")
                                        || tag.equalsIgnoreCase("updated") || tag.equalsIgnoreCase("date"))
                                        && date == null) {
                                    date = trimmed;
                                } else if (tag.equalsIgnoreCase("source") && itemSource == null) {
                                    itemSource = trimmed;
                                } else if ((tag.equalsIgnoreCase("description") || tag.equalsIgnoreCase("summary")
                                        || tag.equalsIgnoreCase("content")) && summary == null) {
                                    summary = trimmed;
                                }
                            }
                        }
                        break;
                    case XmlPullParser.END_TAG:
                        if (local.equalsIgnoreCase("item") || local.equalsIgnoreCase("entry")) {
                            if (title != null && link != null) {
                                String img = image;
                                if (img == null) {
                                    img = firstImage(summary);
                                }
                                String outlet = (source.usesItemSource && itemSource != null && !itemSource.isEmpty())
                                        ? clean(itemSource) : source.name;
                                // An aggregator's own topic is not a category: its items are
                                // classified from the words in the headline only.
                                String hint = source.usesItemSource ? "all" : source.hint;
                                NewsItem item = new NewsItem(clean(title), link.trim(), outlet,
                                        parseDate(date), img, hint, source.usesItemSource);
                                item.outletHost = BlockList.hostOf(
                                        source.usesItemSource && itemSourceUrl != null
                                                ? itemSourceUrl : source.url);
                                out.add(item);
                            }
                            inItem = false;
                        }
                        tag = null;
                        break;
                    default:
                        break;
                }
                event = parser.next();
            }
        } catch (Exception ignored) {
            // A broken feed should never take the whole refresh down.
        }
        return out;
    }

    /**
     * Feed XML in the wild carries stray control characters and HTML entities that
     * make a strict parser give up, which would silently drop a whole source.
     */
    static String sanitize(String text) {
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\t' || c == '\n' || c == '\r' || (c >= 0x20 && c <= 0xD7FF) || c >= 0xE000) {
                sb.append(c);
            }
        }
        String clean = sb.toString()
                .replace("&nbsp;", " ")
                .replace("&mdash;", "\u2014")
                .replace("&ndash;", "\u2013")
                .replace("&hellip;", "\u2026")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&laquo;", "\u00AB")
                .replace("&raquo;", "\u00BB")
                .replace("&rsquo;", "\u2019")
                .replace("&lsquo;", "\u2018")
                .replace("&ldquo;", "\u201C")
                .replace("&rdquo;", "\u201D")
                .replace("&bull;", "\u2022")
                .replace("&copy;", "\u00A9")
                .replace("&reg;", "\u00AE")
                .replace("&trade;", "\u2122")
                .replace("&thinsp;", " ")
                .replace("&ensp;", " ")
                .replace("&emsp;", " ")
                .replace("&middot;", "\u00B7")
                .replace("&zwnj;", "")
                .replace("&zwj;", "")
                .replace("&rlm;", "")
                .replace("&lrm;", "");
        return clean.replaceAll("&(?!(?:[a-zA-Z]+|#\\d+|#x[0-9a-fA-F]+);)", "&amp;");
    }

    private static boolean looksLikeImage(String url) {
        return IMAGE_EXT.matcher(url).find();
    }

    private static String firstImage(String html) {
        if (html == null) {
            return null;
        }
        Matcher m = IMG_TAG.matcher(html);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private static String clean(String raw) {
        String text = TAGS.matcher(raw).replaceAll(" ");
        text = SPACES.matcher(text).replaceAll(" ").trim();
        return text;
    }

    public static long parseDate(String value) {
        if (value == null || value.isEmpty()) {
            return 0L;
        }
        String[] patterns = new String[]{
                "EEE, dd MMM yyyy HH:mm:ss Z",
                "EEE, dd MMM yyyy HH:mm:ss zzz",
                "EEE, d MMM yyyy HH:mm:ss Z",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd HH:mm:ss"
        };
        for (String pattern : patterns) {
            try {
                SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.US);
                if (pattern.contains("'Z'")) {
                    format.setTimeZone(TimeZone.getTimeZone("UTC"));
                }
                Date parsed = format.parse(value);
                if (parsed != null) {
                    return parsed.getTime();
                }
            } catch (Exception ignored) {
                // try the next pattern
            }
        }
        return 0L;
    }
}
