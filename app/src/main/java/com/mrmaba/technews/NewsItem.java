package com.mrmaba.technews;

/** One headline from one feed. */
public class NewsItem {
    public final String title;
    public final String link;
    public final String source;
    public final long publishedAt;
    public final String imageUrl;
    /** Category hint from the feed the story came from ("ai", "screen", "phones", "all"). */
    public final String hint;
    /** True when the story came from a Google News aggregator rather than a direct outlet feed. */
    public final boolean aggregated;
    /** The outlet's own domain, used for the logo fallback when no picture is found. */
    public String outletHost;

    public NewsItem(String title, String link, String source, long publishedAt, String imageUrl) {
        this(title, link, source, publishedAt, imageUrl, "all", false);
    }

    public NewsItem(String title, String link, String source, long publishedAt, String imageUrl, String hint) {
        this(title, link, source, publishedAt, imageUrl, hint, false);
    }

    public NewsItem(String title, String link, String source, long publishedAt, String imageUrl, String hint,
                    boolean aggregated) {
        this.title = title;
        this.link = link;
        this.source = source;
        this.publishedAt = publishedAt;
        this.imageUrl = imageUrl;
        this.hint = hint == null ? "all" : hint;
        this.aggregated = aggregated;
    }
}
