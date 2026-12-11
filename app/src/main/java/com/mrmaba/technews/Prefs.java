package com.mrmaba.technews;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/** Small settings store: notification switches, digest time and per-source switches. */
public final class Prefs {

    private static final String FILE = "nabd_prefs";
    private static final String KEY_NOTIFY = "notify_new";
    private static final String KEY_DIGEST = "digest_enabled";
    private static final String KEY_DIGEST_HOUR = "digest_hour";
    private static final String KEY_DIGEST_MINUTE = "digest_minute";
    private static final String KEY_DISABLED = "disabled_sources";
    private static final String KEY_LAST_SEEN = "last_seen_link";

    private final SharedPreferences prefs;

    public Prefs(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean notifyNew() {
        return prefs.getBoolean(KEY_NOTIFY, true);
    }

    public void setNotifyNew(boolean value) {
        prefs.edit().putBoolean(KEY_NOTIFY, value).apply();
    }

    public boolean adBlockEnabled() {
        return prefs.getBoolean("ad_block", true);
    }

    public void setAdBlockEnabled(boolean value) {
        prefs.edit().putBoolean("ad_block", value).apply();
    }

    public boolean digestEnabled() {
        return prefs.getBoolean(KEY_DIGEST, false);
    }

    public void setDigestEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_DIGEST, value).apply();
    }

    public int digestHour() {
        return prefs.getInt(KEY_DIGEST_HOUR, 8);
    }

    public int digestMinute() {
        return prefs.getInt(KEY_DIGEST_MINUTE, 0);
    }

    public void setDigestTime(int hour, int minute) {
        prefs.edit().putInt(KEY_DIGEST_HOUR, hour).putInt(KEY_DIGEST_MINUTE, minute).apply();
    }

    public Set<String> disabledSources() {
        return new HashSet<>(prefs.getStringSet(KEY_DISABLED, new HashSet<String>()));
    }

    public void setSourceEnabled(String url, boolean enabled) {
        Set<String> disabled = disabledSources();
        if (enabled) {
            disabled.remove(url);
        } else {
            disabled.add(url);
        }
        prefs.edit().putStringSet(KEY_DISABLED, disabled).apply();
    }

    public boolean isSourceEnabled(String url) {
        return !disabledSources().contains(url);
    }

    public int tabCount(String id) {
        return prefs.getInt("tab_" + id, 0);
    }

    public void incrementTab(String id) {
        prefs.edit().putInt("tab_" + id, tabCount(id) + 1).apply();
    }

    /** The tab he opens most, so the app can start there; الكل stays one tap away. */
    public String preferredTab() {
        String best = "all";
        int bestCount = -1;
        for (Categories.Category category : Categories.Category.values()) {
            int count = tabCount(category.id);
            if (count > bestCount) {
                bestCount = count;
                best = category.id;
            }
        }
        return best;
    }

    public int lastBuildCode() {
        return prefs.getInt("last_build_code", 0);
    }

    public void setLastBuildCode(int code) {
        prefs.edit().putInt("last_build_code", code).apply();
    }

    public String lastSeenLink() {
        return prefs.getString(KEY_LAST_SEEN, null);
    }

    public void setLastSeenLink(String link) {
        prefs.edit().putString(KEY_LAST_SEEN, link).apply();
    }
}
