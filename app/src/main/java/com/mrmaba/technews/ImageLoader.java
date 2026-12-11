package com.mrmaba.technews;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tiny thumbnail loader: memory cache, three worker threads, no image library. */
public final class ImageLoader {

    private static ImageLoader instance;

    private final LruCache<String, Bitmap> cache;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());

    private ImageLoader() {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        cache = new LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount() / 1024;
            }
        };
    }

    public static synchronized ImageLoader get() {
        if (instance == null) {
            instance = new ImageLoader();
        }
        return instance;
    }

    public void load(final String url, final ImageView view) {
        load(url, view, url);
    }

    /**
     * Tries each address in turn and stops at the first one that decodes. Used for
     * the fallback chain, where a publisher logo may be missing from one service.
     */
    public void loadChain(final String[] urls, final ImageView view, final Object token) {
        if (view == null) {
            return;
        }
        view.setTag(token);
        if (urls == null || urls.length == 0) {
            view.setImageDrawable(null);
            return;
        }
        for (String url : urls) {
            if (url == null) {
                continue;
            }
            Bitmap hit = cache.get(url);
            if (hit != null) {
                view.setImageBitmap(hit);
                return;
            }
        }
        view.setImageDrawable(null);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap found = null;
                for (String url : urls) {
                    if (url == null) {
                        continue;
                    }
                    found = cache.get(url);
                    if (found == null) {
                        found = download(url);
                        if (found != null) {
                            cache.put(url, found);
                        }
                    }
                    if (found != null) {
                        break;
                    }
                }
                final Bitmap bitmap = found;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (bitmap != null && token != null && token.equals(view.getTag())) {
                            view.setImageBitmap(bitmap);
                        }
                    }
                });
            }
        });
    }

    /**
     * Loads an image into a view that belongs to one row. The token is what that row
     * was bound to, so a recycled view never shows the previous story's picture.
     */
    public void load(final String url, final ImageView view, final Object token) {
        if (view == null) {
            return;
        }
        if (url == null || url.isEmpty()) {
            view.setTag(token);
            view.setImageDrawable(null);
            return;
        }
        Bitmap cached = cache.get(url);
        if (cached != null) {
            view.setTag(token);
            view.setImageBitmap(cached);
            return;
        }
        view.setTag(token);
        view.setImageDrawable(null);
        pool.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = download(url);
                if (bitmap != null) {
                    cache.put(url, bitmap);
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (bitmap != null && token != null && token.equals(view.getTag())) {
                            view.setImageBitmap(bitmap);
                        }
                    }
                });
            }
        });
    }

    private Bitmap download(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(12000);
            connection.setRequestProperty("User-Agent", "NabdTech/1.4 (Android)");
            connection.connect();
            InputStream stream = connection.getInputStream();
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(stream, null, bounds);
            stream.close();
            connection.disconnect();

            int sample = 1;
            int target = 220;
            int largest = Math.max(bounds.outWidth, bounds.outHeight);
            while (largest / sample > target * 2) {
                sample *= 2;
            }

            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(12000);
            connection.setRequestProperty("User-Agent", "NabdTech/1.4 (Android)");
            InputStream second = connection.getInputStream();
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeStream(second, null, options);
            second.close();
            return bitmap;
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}
