package com.mrmaba.technews;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Arabic technology sources only. Every entry was checked for a working feed,
 * real items and sane dates.
 */
public final class FeedSource {

    public final String name;
    public final String url;
    /** True for aggregator feeds that name the original outlet on each item. */
    public final boolean usesItemSource;
    /** Category this feed is built around, used when a story has no clear keyword. */
    public final String hint;

    public FeedSource(String name, String url, boolean usesItemSource, String hint) {
        this.name = name;
        this.url = url;
        this.usesItemSource = usesItemSource;
        this.hint = hint;
    }

    public static final List<FeedSource> ALL = Collections.unmodifiableList(Arrays.asList(
            new FeedSource("البوابة العربية للأخبار التقنية", "https://aitnews.com/feed/", false, "all"),
            new FeedSource("عرب هاردوير", "https://www.arabhardware.net/feed/", false, "all"),
            new FeedSource("عالم التقنية", "https://www.tech-wd.com/wd/feed/", false, "all"),
            new FeedSource("آيفون إسلام", "https://www.iphoneislam.com/feed", false, "phones"),
            new FeedSource("أخبار جوجل - تقنية (مصر)",
                    "https://news.google.com/rss/headlines/section/topic/TECHNOLOGY?hl=ar&gl=EG&ceid=EG:ar", true, "all"),
            new FeedSource("أخبار جوجل - أندرويد",
                    "https://news.google.com/rss/search?q=%D8%A3%D9%86%D8%AF%D8%B1%D9%88%D9%8A%D8%AF&hl=ar&gl=EG&ceid=EG:ar", true, "phones"),
            new FeedSource("أخبار جوجل - الذكاء الاصطناعي",
                    "https://news.google.com/rss/search?q=%D8%A7%D9%84%D8%B0%D9%83%D8%A7%D8%A1%20%D8%A7%D9%84%D8%A7%D8%B5%D8%B7%D9%86%D8%A7%D8%B9%D9%8A&hl=ar&gl=EG&ceid=EG:ar", true, "ai"),
            new FeedSource("أخبار جوجل - أفلام",
                    "https://news.google.com/rss/search?q=%D8%A3%D9%81%D9%84%D8%A7%D9%85&hl=ar&gl=EG&ceid=EG:ar", true, "screen"),
            new FeedSource("أخبار جوجل - خيال علمي",
                    "https://news.google.com/rss/search?q=%D8%AE%D9%8A%D8%A7%D9%84%20%D8%B9%D9%84%D9%85%D9%8A&hl=ar&gl=EG&ceid=EG:ar", true, "screen")
    ));

    public static FeedSource byUrl(String url) {
        for (FeedSource source : ALL) {
            if (source.url.equals(url)) {
                return source;
            }
        }
        return null;
    }
}
