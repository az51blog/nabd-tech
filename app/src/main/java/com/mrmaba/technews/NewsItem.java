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

    public NewsItem(String title, String link, String source, long publishedAt, String imageUrl) {
        this(title, link, source, publishedAt, imageUrl, "all");
    }

    public NewsItem(String title, String link, String source, long publishedAt, String imageUrl, String hint) {
        this.title = title;
        this.link = link;
        this.source = source;
        this.publishedAt = publishedAt;
        this.imageUrl = imageUrl;
        this.hint = hint == null ? "all" : hint;
    }
}
