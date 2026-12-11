package com.mrmaba.technews;

import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Domain matcher for the local blocklist. A blocked entry also covers its subdomains,
 * and a few URL path fragments catch popup scripts served from domains that rotate.
 */
public final class BlockList {

    private final Set<String> domains = new HashSet<>();
    private final Set<String> fragments = new HashSet<>();

    public void add(String line) {
        String value = line.trim();
        if (value.isEmpty() || value.startsWith("#")) {
            return;
        }
        if (value.contains("/")) {
            fragments.add(value.toLowerCase(Locale.ROOT));
        } else {
            domains.add(value.toLowerCase(Locale.ROOT));
        }
    }

    public int size() {
        return domains.size() + fragments.size();
    }

    public boolean isBlocked(String url) {
        if (url == null || url.isEmpty()) {
            return false;
        }
        String host = hostOf(url);
        if (host == null) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        for (String fragment : fragments) {
            if (lower.contains(fragment)) {
                return true;
            }
        }
        String[] parts = host.split("\\.");
        for (int i = 0; i < parts.length; i++) {
            String candidate = join(parts, i);
            if (domains.contains(candidate)) {
                return true;
            }
        }
        return false;
    }

    static String hostOf(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (host == null) {
                return null;
            }
            return host.toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            return null;
        }
    }

    private static String join(String[] parts, int from) {
        StringBuilder builder = new StringBuilder();
        for (int i = from; i < parts.length; i++) {
            if (builder.length() > 0) {
                builder.append('.');
            }
            builder.append(parts[i]);
        }
        return builder.toString();
    }
}
