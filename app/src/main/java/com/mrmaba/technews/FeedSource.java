package com.mrmaba.technews;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The feeds the app reads. Arabic sources first, then the big English ones. */
public final class FeedSource {

    public final String name;
    public final String url;

    public FeedSource(String name, String url) {
        this.name = name;
        this.url = url;
    }

    public static final List<FeedSource> ALL = Collections.unmodifiableList(Arrays.asList(
            new FeedSource("البوابة العربية للأخبار التقنية", "https://aitnews.com/feed/"),
            new FeedSource("عرب هاردوير", "https://www.arabhardware.net/feed/"),
            new FeedSource("تقنية بالعربي", "https://www.tech-wd.com/wd/feed/"),
            new FeedSource("Engadget", "https://www.engadget.com/rss.xml"),
            new FeedSource("The Verge", "https://www.theverge.com/rss/index.xml"),
            new FeedSource("Ars Technica", "https://feeds.arstechnica.com/arstechnica/index"),
            new FeedSource("TechCrunch", "https://techcrunch.com/feed/"),
            new FeedSource("GSMArena", "https://www.gsmarena.com/rss-news-reviews.php3"),
            new FeedSource("XDA Developers", "https://www.xda-developers.com/feed/")
    ));
}
