package com.mrmaba.technews;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.Random;

/**
 * Ad and popup blocking for the article reader: a blocklist shipped in the APK
 * (never fetched at runtime) plus a small DOM script with a random name per load.
 */
public final class AdBlocker {

    private static final String LIST_ASSET = "adblock/hosts.txt";
    private static final String SCRIPT_ASSET = "adblock/inject.js";

    private final BlockList blockList = new BlockList();
    private String scriptTemplate;
    private final Random random = new Random();

    public AdBlocker(Context context) {
        Context app = context.getApplicationContext();
        loadList(app);
        loadScript(app);
    }

    private void loadList(Context context) {
        InputStream in = null;
        try {
            in = context.getAssets().open(LIST_ASSET);
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                blockList.add(line);
            }
        } catch (Exception ignored) {
            // an empty list still leaves the DOM script and popup blocking working
        } finally {
            close(in);
        }
    }

    private void loadScript(Context context) {
        InputStream in = null;
        try {
            in = context.getAssets().open(SCRIPT_ASSET);
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
            scriptTemplate = builder.toString();
        } catch (Exception ignored) {
            scriptTemplate = null;
        } finally {
            close(in);
        }
    }

    public boolean isBlocked(String url) {
        return blockList.isBlocked(url);
    }

    public int blocklistSize() {
        return blockList.size();
    }

    /** The DOM script with a fresh random prefix, so the same fingerprint is never reused. */
    public String script() {
        if (scriptTemplate == null) {
            return null;
        }
        StringBuilder token = new StringBuilder();
        String alphabet = "abcdefghijklmnopqrstuvwxyz";
        for (int i = 0; i < 8; i++) {
            token.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return scriptTemplate.replace("__RAND__", token.toString().toLowerCase(Locale.ROOT));
    }

    private static void close(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (Exception ignored) {
                // nothing to do
            }
        }
    }
}
