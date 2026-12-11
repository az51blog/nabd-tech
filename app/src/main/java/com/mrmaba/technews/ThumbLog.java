package com.mrmaba.technews;

import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;

/** The thumbnail trail: what was resolved, what was downloaded, and what failed. */
public final class ThumbLog {

    private static final String TAG = "NabdThumbs";
    private static final int MAX = 60;
    private static final LinkedList<String> LINES = new LinkedList<>();

    private ThumbLog() {
    }

    public static void add(String line) {
        String stamped = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + line;
        Log.d(TAG, stamped);
        synchronized (LINES) {
            LINES.addFirst(stamped);
            while (LINES.size() > MAX) {
                LINES.removeLast();
            }
        }
    }

    public static List<String> lines() {
        synchronized (LINES) {
            return new ArrayList<>(LINES);
        }
    }

    public static void clear() {
        synchronized (LINES) {
            LINES.clear();
        }
    }
}
