package com.mrmaba.technews;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Stories kept on the device to read later. */
public final class SavedStore {

    private final File file;

    public SavedStore(Context context) {
        this.file = new File(context.getApplicationContext().getFilesDir(), "saved.json");
    }

    public List<NewsItem> all() {
        List<NewsItem> items = new ArrayList<>();
        if (!file.exists()) {
            return items;
        }
        try {
            FileInputStream in = new FileInputStream(file);
            byte[] buffer = new byte[(int) file.length()];
            int read = in.read(buffer);
            in.close();
            String text = new String(buffer, 0, Math.max(read, 0), "UTF-8");
            JSONArray array = new JSONArray(text);
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                items.add(new NewsItem(
                        o.optString("t"),
                        o.optString("l"),
                        o.optString("s"),
                        o.optLong("d"),
                        o.optString("i", null)
                ));
            }
        } catch (Exception ignored) {
            items.clear();
        }
        return items;
    }

    public boolean isSaved(String link) {
        for (NewsItem item : all()) {
            if (item.link != null && item.link.equals(link)) {
                return true;
            }
        }
        return false;
    }

    public void toggle(NewsItem item) {
        List<NewsItem> items = all();
        boolean removed = false;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).link != null && items.get(i).link.equals(item.link)) {
                items.remove(i);
                removed = true;
                break;
            }
        }
        if (!removed) {
            items.add(0, item);
        }
        write(items);
    }

    public void remove(String link) {
        List<NewsItem> items = all();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).link != null && items.get(i).link.equals(link)) {
                items.remove(i);
                break;
            }
        }
        write(items);
    }

    private void write(List<NewsItem> items) {
        try {
            JSONArray array = new JSONArray();
            for (NewsItem item : items) {
                JSONObject o = new JSONObject();
                o.put("t", item.title);
                o.put("l", item.link);
                o.put("s", item.source);
                o.put("d", item.publishedAt);
                if (item.imageUrl != null) {
                    o.put("i", item.imageUrl);
                }
                array.put(o);
            }
            FileOutputStream out = new FileOutputStream(file);
            out.write(array.toString().getBytes("UTF-8"));
            out.close();
        } catch (Exception ignored) {
            // best effort
        }
    }
}
