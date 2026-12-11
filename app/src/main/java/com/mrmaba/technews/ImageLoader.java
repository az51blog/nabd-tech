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

    /** A real phone browser, because several image hosts refuse anything else. */
    static final String MOBILE_UA = "Mozilla/5.0 (Linux; Android 13; SM-G991B) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    private final java.util.Set<String> decoded =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /** True once this exact image address has been downloaded and decoded here. */
    public boolean succeeded(String url) {
        return url != null && decoded.contains(url);
    }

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

    /** Every download is logged: which address, what came back, and why it failed. */
    private static String host(String url) {
        String host = BlockList.hostOf(url);
        return host == null ? String.valueOf(url) : host;
    }

    /**
     * One HTTP request per image. The old code opened the same address twice (once
     * for the size, once for the pixels), and a CDN that refuses the second request
     * turned a good picture into a silent failure.
     */
    private Bitmap download(String url) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(12000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", MOBILE_UA);
            connection.setRequestProperty("Accept", "image/*,*/*;q=0.8");
            connection.setRequestProperty("Accept-Language", "ar,en;q=0.8");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 400) {
                ThumbLog.add("download http " + code + " " + host(url));
                return null;
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            java.io.InputStream stream = connection.getInputStream();
            byte[] buffer = new byte[8192];
            int read;
            try {
                while ((read = stream.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                    if (out.size() > 6 * 1024 * 1024) {
                        break;
                    }
                }
            } finally {
                stream.close();
            }
            byte[] bytes = out.toByteArray();
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
            int sample = 1;
            int largest = Math.max(bounds.outWidth, bounds.outHeight);
            while (largest / sample > 440) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap == null) {
                ThumbLog.add("decode failed " + bytes.length + "B " + host(url));
                return null;
            }
            decoded.add(url);
            ThumbLog.add("download " + code + " " + bitmap.getWidth() + "x" + bitmap.getHeight() + " " + host(url));
            return bitmap;
        } catch (Exception e) {
            ThumbLog.add("download failed " + e.getClass().getSimpleName() + " " + host(url));
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}
