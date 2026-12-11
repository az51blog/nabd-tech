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

    public FeedSource(String name, String url, boolean usesItemSource) {
        this.name = name;
        this.url = url;
        this.usesItemSource = usesItemSource;
    }

    public static final List<FeedSource> ALL = Collections.unmodifiableList(Arrays.asList(
            new FeedSource("البوابة العربية للأخبار التقنية", "https://aitnews.com/feed/", false),
            new FeedSource("عرب هاردوير", "https://www.arabhardware.net/feed/", false),
            new FeedSource("عالم التقنية", "https://www.tech-wd.com/wd/feed/", false),
            new FeedSource("آيفون إسلام", "https://www.iphoneislam.com/feed", false),
            new FeedSource("أخبار جوجل - تقنية (مصر)",
                    "https://news.google.com/rss/headlines/section/topic/TECHNOLOGY?hl=ar&gl=EG&ceid=EG:ar", true),
            new FeedSource("أخبار جوجل - أندرويد",
                    "https://news.google.com/rss/search?q=%D8%A3%D9%86%D8%AF%D8%B1%D9%88%D9%8A%D8%AF&hl=ar&gl=EG&ceid=EG:ar", true)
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
